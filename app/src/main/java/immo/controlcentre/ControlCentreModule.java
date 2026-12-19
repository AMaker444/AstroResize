package immo.controlcentre;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.UserManager;
import android.util.Log;
import android.os.Handler;
import android.os.Looper;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import io.github.libxposed.api.XposedInterface.HookHandle;
import io.github.libxposed.api.XposedModule;
import immo.launcher.LauncherModule;
import immo.launcher.LauncherSettings;
import astro.resize.LockeryModule;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.WeakHashMap;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;

public final class ControlCentreModule extends XposedModule {
    static final String TAG = "ControlCentreGrid";
    private static final String HOST = "com.android.systemui";
    private final WeakHashMap<FrameLayout, PanelSession> sessions = new WeakHashMap<>();
    private final LockeryModule widgets = new LockeryModule();
    private String process;
    private ClassLoader panelLoader;
    private volatile boolean retiring;
    private Oos15UnifiedGrid oos15;
    private SystemUiGlassHooker sysUiGlass;
    private NotificationGroupStackHooker notifStack;
    private NativeLockClockResizeHooker lockClockResize;
    private LockScreenNotificationStyleHooker lockNotifStyle;
    private LauncherModule launcher;
    private volatile boolean systemUiBootstrapped;
    private volatile boolean launcherBootstrapped;
    private HookHandle bootTriggerHook;
    private BroadcastReceiver unlockReceiver;

    @Override public void onModuleLoaded(ModuleLoadedParam param) {
        process = param.getProcessName();
    }

    @Override public void onPackageReady(PackageReadyParam param) {
        if (!param.getPackageName().equals(process)) return;
        ClassLoader loader = param.getClassLoader();
        panelLoader = loader;

        if (HOST.equals(process)) {
            installSystemUiDeferredBootstrap(loader);
            return;
        }
        if (LauncherSettings.PACKAGE.equals(process)) {
            installLauncherDeferredBootstrap(loader);
            return;
        }
        if ("com.oplus.wallpapers".equals(process)) {
            installWallpapersDeferredBootstrap(loader);
        }
    }

    private static boolean isUnlocked(Context ctx) {
        if (ctx == null) return false;
        try {
            UserManager um = ctx.getSystemService(UserManager.class);
            return um == null || um.isUserUnlocked();
        } catch (Throwable ignored) {
            return false;
        }
    }

    private void runAfterUserUnlocked(Context context, Runnable action) {
        if (retiring || action == null) return;
        if (isUnlocked(context)) {
            new Handler(Looper.getMainLooper()).post(action);
            return;
        }
        try {
            Context appCtx = context.getApplicationContext();
            if (appCtx == null) appCtx = context;
            final Context finalCtx = appCtx;
            BroadcastReceiver receiver = new BroadcastReceiver() {
                @Override public void onReceive(Context c, Intent intent) {
                    try { finalCtx.unregisterReceiver(this); } catch (Throwable ignored) {}
                    if (unlockReceiver == this) unlockReceiver = null;
                    if (!retiring) {
                        new Handler(Looper.getMainLooper()).postDelayed(action, 900L);
                    }
                }
            };
            unlockReceiver = receiver;
            appCtx.registerReceiver(receiver, new IntentFilter(Intent.ACTION_USER_UNLOCKED), Context.RECEIVER_EXPORTED);
            log(Log.INFO, TAG, "Direct Boot active in " + process + " — deferring AstroResize until ACTION_USER_UNLOCKED");
        } catch (Throwable t) {
            log(Log.WARN, TAG, "Unable to register unlock receiver: " + t);
        }
    }

    /**
     * Installs ONLY ONE passive trigger hook inside SystemUI during onPackageReady.
     * ZERO bootclasspath hooks, ZERO getRemotePreferences() IPC, ZERO premature <clinit> at boot!
     * Once the user is unlocked, activates Oos15UnifiedGrid + SystemUiGlassHooker cleanly.
     */
    private void installSystemUiDeferredBootstrap(ClassLoader loader) {
        try {
            Class<?> oos15Ctrl = Class.forName(
                    "com.oplus.systemui.plugins.qs.OplusQSRootViewController", false, loader);
            Method onAttach = oos15Ctrl.getDeclaredMethod("onViewAttached");
            final List<Object> pendingControllers = new ArrayList<>();
            bootTriggerHook = hook(onAttach).intercept(chain -> {
                Object res = chain.proceed();
                try {
                    Object ctrl = chain.getThisObject();
                    if (!systemUiBootstrapped && ctrl != null) {
                        Field mView = null;
                        Class<?> c = ctrl.getClass();
                        while (c != null && c != Object.class && mView == null) {
                            try { mView = c.getDeclaredField("mView"); mView.setAccessible(true); }
                            catch (NoSuchFieldException ignored) { c = c.getSuperclass(); }
                        }
                        View v = (mView != null && mView.get(ctrl) instanceof View view) ? view : null;
                        if (v != null) {
                            synchronized (pendingControllers) {
                                if (!pendingControllers.contains(ctrl)) pendingControllers.add(ctrl);
                            }
                            if (unlockReceiver == null && !systemUiBootstrapped) {
                                runAfterUserUnlocked(v.getContext(), () -> activateSystemUiOos15(loader, pendingControllers));
                            }
                        }
                    } else if (systemUiBootstrapped && oos15 != null && ctrl != null) {
                        oos15.attachControllerIfNeeded(ctrl);
                    }
                } catch (Throwable ignored) {}
                return res;
            });
            log(Log.INFO, TAG, "AstroResize OOS15 deferred SystemUI trigger armed");
            return;
        } catch (ClassNotFoundException | NoSuchMethodException ignored) {
            // Not OOS15 (e.g. ColorOS 16) — fall back to standard PanelSession path
        } catch (Throwable t) {
            log(Log.WARN, TAG, "OOS15 trigger arm error: " + t);
        }

        // ColorOS 16 fallback
        try {
            installPanel(loader);
            sysUiGlass = SystemUiGlassHooker.install(this, loader);
            notifStack = NotificationGroupStackHooker.install(this, loader);
            lockClockResize = NativeLockClockResizeHooker.install(this, loader, false);
            lockNotifStyle = LockScreenNotificationStyleHooker.install(this, loader);
            widgets.install(this, process);
        } catch (Throwable t) {
            log(Log.WARN, TAG, "Fallback SystemUI init error: " + t);
        }
    }

    private synchronized void activateSystemUiOos15(ClassLoader loader, List<Object> pendingControllers) {
        if (retiring || systemUiBootstrapped) return;
        systemUiBootstrapped = true;
        try {
            oos15 = Oos15UnifiedGrid.install(this, loader);
            if (oos15 != null) {
                synchronized (pendingControllers) {
                    for (Object ctrl : pendingControllers) {
                        oos15.attachControllerIfNeeded(ctrl);
                    }
                    pendingControllers.clear();
                }
            }
        } catch (Throwable t) {
            log(Log.WARN, TAG, "Oos15UnifiedGrid activate error: " + t);
        }
        try {
            sysUiGlass = SystemUiGlassHooker.install(this, loader);
        } catch (Throwable t) {
            log(Log.WARN, TAG, "SystemUiGlassHooker activate error: " + t);
        }
        try {
            notifStack = NotificationGroupStackHooker.install(this, loader);
        } catch (Throwable t) {
            log(Log.WARN, TAG, "NotificationGroupStackHooker activate error: " + t);
        }
        try {
            lockClockResize = NativeLockClockResizeHooker.install(this, loader, false);
        } catch (Throwable t) {
            log(Log.WARN, TAG, "NativeLockClockResizeHooker activate error: " + t);
        }
        try {
            lockNotifStyle = LockScreenNotificationStyleHooker.install(this, loader);
        } catch (Throwable t) {
            log(Log.WARN, TAG, "LockScreenNotificationStyleHooker activate error: " + t);
        }
        try {
            widgets.install(this, process);
        } catch (Throwable t) {
            log(Log.WARN, TAG, "Lockery activate error: " + t);
        }
        log(Log.INFO, TAG, "AstroResize SystemUI activated safely after unlock");
    }

    /**
     * Installs ONLY ONE lightweight trigger hook on Launcher.onCreate so Launcher hooks
     * never touch remote preferences or bootclasspath before user unlock.
     */
    private void installLauncherDeferredBootstrap(ClassLoader loader) {
        try {
            Class<?> launcherCls = Class.forName("com.android.launcher.Launcher", false, loader);
            Method onResume = null;
            Class<?> c = launcherCls;
            while (c != null && c != Object.class && onResume == null) {
                try { onResume = c.getDeclaredMethod("onResume"); onResume.setAccessible(true); }
                catch (NoSuchMethodException ignored) { c = c.getSuperclass(); }
            }
            if (onResume != null) {
                bootTriggerHook = hook(onResume).intercept(chain -> {
                    Object res = chain.proceed();
                    try {
                        if (!launcherBootstrapped && chain.getThisObject() instanceof Context ctx && isUnlocked(ctx)) {
                            synchronized (ControlCentreModule.this) {
                                if (!launcherBootstrapped && !retiring) {
                                    launcherBootstrapped = true;
                                    launcher = new LauncherModule();
                                    launcher.install(ControlCentreModule.this, loader);
                                    log(Log.INFO, TAG, "AstroResize Launcher activated safely after unlock");
                                }
                            }
                        }
                    } catch (Throwable t) {
                        log(Log.WARN, TAG, "Launcher activate error: " + t);
                    }
                    return res;
                });
                log(Log.INFO, TAG, "AstroResize deferred Launcher trigger armed");
                return;
            }
        } catch (Throwable t) {
            log(Log.WARN, TAG, "Launcher trigger fallback: " + t);
        }
        try {
            launcher = new LauncherModule();
            launcher.install(this, loader);
        } catch (Throwable t) {
            log(Log.WARN, TAG, "LauncherModule init error: " + t);
        }
    }

    /**
     * Never hooks com.oplus.wallpapers during boot! Only activates Lockery if user opens
     * the Lock Screen Wallpaper Editor activity AND has widgets configured.
     */
    private void installWallpapersDeferredBootstrap(ClassLoader loader) {
        // Install LockViewHolder & OplusKeyguardStyleClock hooks IMMEDIATELY in com.oplus.wallpapers
        // (zero bootclasspath hooks — com.oplus.wallpapers only starts when user opens Wallpapers & Style!)
        try {
            lockClockResize = NativeLockClockResizeHooker.install(this, loader, true);
        } catch (Throwable t) {
            log(Log.WARN, TAG, "Wallpapers NativeLockClockResizeHooker error: " + t);
        }
        try {
            widgets.install(this, process);
        } catch (Throwable ignored) {}
    }

    @Override public boolean onHotReloading(HotReloadingParam param) {
        try {
            onMain(() -> {
                List<Object> controllers = new ArrayList<>();
                for (PanelSession session : sessions.values()) controllers.add(session.controller());
                param.setSavedInstanceState(new Object[]{panelLoader, controllers, widgets.snapshot()});
                retiring = true;
                widgets.close();
                for (PanelSession session : sessions.values()) session.close();
                sessions.clear();
                if (oos15 != null) {
                    oos15.close();
                    oos15 = null;
                }
                if (sysUiGlass != null) {
                    sysUiGlass.close();
                    sysUiGlass = null;
                }
                if (notifStack != null) {
                    notifStack.close();
                    notifStack = null;
                }
                if (lockClockResize != null) {
                    lockClockResize.close();
                    lockClockResize = null;
                }
                if (lockNotifStyle != null) {
                    lockNotifStyle.close();
                    lockNotifStyle = null;
                }
                if (bootTriggerHook != null) { try { bootTriggerHook.unhook(); } catch (Throwable ignored) {} bootTriggerHook = null; }
                if (launcher != null) {
                    launcher.close();
                    launcher = null;
                }
                return null;
            });
            return true;
        } catch (Exception error) {
            log(Log.ERROR, TAG, "Unable to retire the running AstroResize module", error);
            return false;
        }
    }

    @Override public void onHotReloaded(HotReloadedParam param) {
        process = param.getProcessName();
        try {
            onMain(() -> {
                Object[] state = (Object[]) param.getSavedInstanceState();
                for (HookHandle handle : param.getOldHookHandles()) handle.unhook();
                widgets.install(this, process);
                widgets.restore(this, process, (List<?>) state[2]);
                if (LauncherSettings.PACKAGE.equals(process) && state[0] instanceof ClassLoader lLoader) {
                    launcher = new LauncherModule();
                    launcher.install(this, lLoader);
                }
                if (state[0] instanceof ClassLoader loader) {
                    PanelSession.Api api = installPanel(loader);
                    sysUiGlass = SystemUiGlassHooker.install(this, loader);
                    if (api == null && oos15 == null) throw new IllegalStateException(panelInstallError);
                    if (api != null) {
                        for (Object controller : (List<?>) state[1]) ensureSession(api, controller);
                    }
                }
                log(Log.INFO, TAG, "Hot reload applied in " + process);
                return null;
            });
        } catch (Exception error) {
            Throwable cause = error instanceof java.util.concurrent.ExecutionException ? error.getCause() : error;
            Log.e(TAG, "Unable to restore AstroResize after hot reload", cause);
            log(Log.ERROR, TAG, "Unable to restore AstroResize after hot reload: " + cause);
            throw new IllegalStateException("Unable to restore AstroResize after hot reload: " + cause, cause);
        }
    }

    private static <T> T onMain(Callable<T> work) throws Exception {
        if (Looper.myLooper() == Looper.getMainLooper()) return work.call();
        FutureTask<T> task = new FutureTask<>(work);
        if (!new Handler(Looper.getMainLooper()).post(task)) {
            throw new IllegalStateException("SystemUI main thread is unavailable");
        }
        return task.get();
    }

    private String panelInstallError;

    private PanelSession.Api installPanel(ClassLoader loader) {
        panelLoader = loader;
        List<HookHandle> hooks = new ArrayList<>();
        String stage = "resolving ColorOS classes and members";
        try {
            PanelSession.Api api = new PanelSession.Api(loader);
            Method attach = api.controller.getDeclaredMethod("onViewAttached");
            Method detach = api.controller.getDeclaredMethod("onViewDetached");
            Method expand = api.controller.getDeclaredMethod("updatePanelExpanded", boolean.class);
            stage = "registering animation hooks";
            api.animation.install(this, this::swipeSession, hooks);
            api.widgets.install(this, hooks);
            installTileDialogAnchors(loader, hooks);
            stage = "registering page gesture hooks";
            installGridPaging(loader, hooks);
            stage = "registering editor and panel lifecycle hooks";
            installRecommendedCatalog(api, hooks);
            installCatalogOverflow(api, hooks);
            installPluginEditing(api, hooks);
            hooks.add(hook(attach).intercept(chain -> {
                Object result = chain.proceed();
                ensureSession(api, chain.getThisObject());
                return result;
            }));
            hooks.add(hook(expand).intercept(chain -> {
                Object result = chain.proceed();
                ensureSession(api, chain.getThisObject());
                try {
                    PanelSession session = sessions.get(api.root.get(chain.getThisObject()));
                    if (session != null && !(boolean) chain.getArg(0)) session.resetPageWhenCollapsed();
                } catch (ReflectiveOperationException | RuntimeException error) {
                    log(Log.WARN, TAG, "Unable to reset the grid page", error);
                }
                return result;
            }));
            hooks.add(hook(detach).intercept(chain -> {
                try {
                    FrameLayout root = (FrameLayout) api.root.get(chain.getThisObject());
                    PanelSession session = sessions.remove(root);
                    if (session != null) session.close();
                } catch (ReflectiveOperationException | RuntimeException error) {
                    log(Log.WARN, TAG, "Unable to detach grid", error);
                }
                return chain.proceed();
            }));
            log(Log.INFO, TAG, "Control centre hooks installed");
            return api;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
            for (int i = hooks.size() - 1; i >= 0; i--) hooks.get(i).unhook();
            String message = "Unsupported control centre contract while " + stage;
            panelInstallError = message + ": " + error;
            // LSPosed's tagged summary and logcat's exception can be collected separately.
            log(Log.WARN, TAG, panelInstallError);
            Log.w(TAG, message, error);
            oos15 = Oos15UnifiedGrid.install(this, loader);
            if (oos15 != null) {
                panelInstallError = null;
            }
            return null;
        }
    }

    private void installTileDialogAnchors(ClassLoader loader, List<HookHandle> hooks) {
        String name = "com.oplus.systemui.viewdialog.ui.animation.DetailAnimationManager";
        try {
            Class<?> animator = loader.loadClass(name);
            Class<?> callback = loader.loadClass(
                    "com.oplusos.systemui.common.viewdialog.model.ViewDialogAnimationManager$AnimationCallBack");
            Method open = animator.getMethod("showDetailFromView", View.class, int.class,
                    loader.loadClass("kotlin.jvm.functions.Function0"), callback);
            Method close = animator.getMethod("hideDetailToView", View.class, String.class, int.class);
            hooks.add(hook(open).intercept(chain -> {
                View anchor = visibleTileAnchor(chain.getArg(0));
                if (anchor == null) return chain.proceed();
                return chain.proceed(new Object[]{anchor, chain.getArg(1), chain.getArg(2), chain.getArg(3)});
            }));
            hooks.add(hook(close).intercept(chain -> {
                View anchor = visibleTileAnchor(chain.getArg(0));
                if (anchor == null) return chain.proceed();
                return chain.proceed(new Object[]{anchor, chain.getArg(1), chain.getArg(2)});
            }));
        } catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
            log(Log.DEBUG, TAG, "Native detail animation anchor is unavailable", unavailable);
        }
    }

    private View visibleTileAnchor(Object source) {
        if (!(source instanceof View stock) || !(stock.getTag() instanceof String spec)) return null;
        for (PanelSession session : sessions.values()) {
            View anchor = session.dialogAnchor(stock, spec);
            if (anchor != null && anchor != stock) return anchor;
        }
        return null;
    }

    private void installPluginEditing(PanelSession.Api api, List<HookHandle> hooks) {
        if (api.pluginTiles == null || api.pluginTiles.setEditing() == null) return;
        try {
            hooks.add(hook(api.pluginTiles.setEditing()).intercept(chain -> {
                // The stock holder draws edit chrome only when it owns the tile.
                if (Boolean.TRUE.equals(chain.getArg(0)) && NativePluginTile.isMounted(chain.getThisObject())) {
                    return null;
                }
                return chain.proceed();
            }));
        } catch (RuntimeException | LinkageError unavailable) {
            log(Log.DEBUG, TAG, "Plug-in editing hook is unavailable", unavailable);
        }
    }

    private void installRecommendedCatalog(PanelSession.Api api, List<HookHandle> hooks) {
        if (api.pluginTiles == null) return;
        try {
            Method enter = api.controller.getDeclaredMethod("enterAddingMode",
                    boolean.class, boolean.class, android.os.Bundle.class);
            hooks.add(hook(enter).intercept(chain -> {
                if (!(boolean) chain.getArg(0) && chain.getArg(2) == null) {
                    PanelSession session = swipeSession(chain.getThisObject());
                    if (session != null && session.usePersonalCatalog()) {
                        return chain.proceed(new Object[]{true, chain.getArg(1), null});
                    }
                }
                return chain.proceed();
            }));
        } catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
            log(Log.DEBUG, TAG, "The recommended tile catalog hook is unavailable", unavailable);
        }
    }

    private void installCatalogOverflow(PanelSession.Api api, List<HookHandle> hooks) {
        try {
            Class<?> intent = api.sendIntent.getParameterTypes()[0];
            Class<?> add = api.controller.getClassLoader().loadClass(intent.getName() + "$AddOneTileIntent");
            Method tileInfo = add.getMethod("getGridTileInfo");
            hooks.add(hook(api.sendIntent).intercept(chain -> {
                Object request = chain.getArg(0);
                if (chain.getArg(1) == api.targetPersonal && add.isInstance(request)) {
                    for (PanelSession session : sessions.values()) {
                        if (!session.usesUnifiedCatalog(chain.getThisObject())) continue;
                        Object info;
                        Object data;
                        try {
                            info = tileInfo.invoke(request);
                            data = api.data.invoke(info);
                        } catch (ReflectiveOperationException | RuntimeException unavailable) {
                            break;
                        }
                        if (data != null && data.getClass().getSimpleName().equals("TilePreviewData")) {
                            return chain.proceed(new Object[]{request, api.targetOther});
                        }
                        if (isDevicePreview(data) && session.addCatalogDevice(info)) return null;
                        break;
                    }
                }
                return chain.proceed();
            }));
        } catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
            log(Log.DEBUG, TAG, "Catalog overflow routing unavailable", unavailable);
        }
    }

    private boolean isDevicePreview(Object data) {
        if (data == null || !data.getClass().getSimpleName().equals("ResourcePreviewData")) return false;
        try {
            Object spec = data.getClass().getMethod("getSpec").invoke(data);
            return spec != null && NativePluginTile.DEVICE_SPEC.equals(spec.toString());
        } catch (ReflectiveOperationException | RuntimeException unavailable) {
            return false;
        }
    }

    private void installGridPaging(ClassLoader loader, List<HookHandle> hooks) throws ReflectiveOperationException {
        for (String name : new String[]{"com.oplus.systemui.plugins.qs.OplusQSRootView",
                "com.oplus.systemui.separate.OplusPanelViewPager"}) {
            Method intercept = loader.loadClass(name).getDeclaredMethod("onInterceptTouchEvent", MotionEvent.class);
            hooks.add(hook(intercept).intercept(chain -> {
                MotionEvent event = (MotionEvent) chain.getArg(0);
                for (PanelSession session : sessions.values()) {
                    if (session.wantsGridSwipe(chain.getThisObject(), event)) return false;
                }
                return chain.proceed();
            }));
        }
        try {
            Class<?> handler = loader.loadClass(
                    "com.oplus.systemui.separate.OplusPanelViewPagerController$TouchHandler");
            Method intercept = handler.getDeclaredMethod("onInterceptTouchEvent", MotionEvent.class);
            hooks.add(hook(intercept).intercept(chain -> {
                MotionEvent event = (MotionEvent) chain.getArg(0);
                // The pager also invokes this handler directly when routing to the QS page.
                for (PanelSession session : sessions.values()) {
                    if (session.wantsGridSwipe(event)) return false;
                }
                return chain.proceed();
            }));
        } catch (ClassNotFoundException | NoSuchMethodException unavailable) {
            // Older pagers route through the view interceptors above.
        }
    }

    private void ensureSession(PanelSession.Api api, Object controller) {
        if (retiring) return;
        try {
            FrameLayout root = (FrameLayout) api.root.get(controller);
            if (root.isAttachedToWindow() && !sessions.containsKey(root)) {
                sessions.put(root, new PanelSession(api, controller, root,
                        getRemotePreferences(PanelSettings.PREFERENCES)));
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
            log(Log.WARN, TAG, "Unable to attach grid", error);
        }
    }

    private PanelSession swipeSession(Object owner) {
        for (PanelSession session : sessions.values()) {
            if (session.hasSwipeTargets(owner)) return session;
        }
        return null;
    }

    static Field field(Class<?> owner, String name) throws NoSuchFieldException {
        Field field = owner.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }
}
