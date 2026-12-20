# Keep Kotlin coroutines, ViewModel factory constructor, and UPnP/DLNA service classes for R8 release builds.
-keep class com.openupnp.app.service.DlnaForegroundService { *; }
-keep class com.openupnp.app.ui.state.DlnaViewModel {
    public <init>(android.app.Application);
}
-dontwarn java.lang.invoke.StringConcatFactory

