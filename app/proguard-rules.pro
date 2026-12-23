# Veto ProGuard/R8 rules
# (Antes referenciava Room e DataStore — bibliotecas que o app nem usa —
# e faltavam as regras de kotlinx.serialization, exigidas com R8 ligado.)

# --- kotlinx.serialization (usado por VetoRepository) ---
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt

-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Serializadores gerados de com.veto.app (AppData)
-keepclasseswithmembers class com.veto.app.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# --- Modelo (deserializado por nome de campo via enum valueOf) ---
-keep class com.veto.app.model.** { *; }

# --- Componentes invocados pelo sistema (manifest) ---
-keep class com.veto.app.service.AppMonitorService { *; }
-keep class com.veto.app.receiver.** { *; }
-keep class com.veto.app.VetoApplication { *; }
