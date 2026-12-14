-dontoptimize
-adaptclassstrings
-repackageclasses tidal.internal
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod,Record,NestHost,NestMembers,PermittedSubclasses

-keep public class cc.tidal.tidal.TidalClient {
    public <init>();
    public void onInitializeClient();
}
-keep class * implements net.fabricmc.api.ModInitializer {
    public <init>();
    public void onInitialize();
}
-keep class * implements net.fabricmc.api.ClientModInitializer {
    public <init>();
    public void onInitializeClient();
}
-keep class cc.tidal.tidal.mixin.** {
    *;
}
-keep class dev.tidal.framegen.mixin.** {
    *;
}
-keep class cc.tidal.tidal.api.** {
    *;
}
-keepclassmembernames enum cc.tidal.** {
    *;
}
-keepclassmembernames enum dev.tidal.** {
    *;
}
