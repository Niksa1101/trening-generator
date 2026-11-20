# SQLCipher (TECH 11.2); kotlinx.serialization i Room donose pravila u bibliotekama.
-keep class net.zetetic.** { *; }

# Zdravstveni podaci se ne loguju: u release-u se Log.v/d/i uklanjaju (TECH 6.6)
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
    public static int i(...);
}

# Logx omotac (T016): i njegovi v/d/i pozivi nestaju u release-u, zajedno sa argumentima
-assumenosideeffects class dev.trening.app.log.Logx {
    public void v(...);
    public void d(...);
    public void i(...);
}
