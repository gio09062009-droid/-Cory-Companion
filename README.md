# Cory Companion

Aplicación Android para usar Cory AI como compañera flotante.

## Primera versión

- Abre la web existente de Cory AI dentro de Android.
- Solicita el permiso de Android para mostrarse sobre otras aplicaciones.
- Inicia una ventana flotante movible con una vista compacta del avatar LivLiv.
- Al tocar el avatar se abre el chat completo; el botón × cierra la ventana flotante.

## Protección del proyecto

- Este repositorio es independiente de `Cory-ia-preview`.
- No modifica la web pública ni el Worker de Cloudflare.
- No guardar API keys, contraseñas ni credenciales en este repositorio.

## Obtener el APK

Cada cambio en `main` inicia **Build Cory Companion APK** en la pestaña **Actions**. Al finalizar correctamente, abrí la ejecución y descargá el artefacto `cory-companion-debug-apk`.

## Estado

Esta es una primera integración experimental. El modo flotante carga una segunda instancia de la web de Cory, por lo que puede consumir más memoria. La vista compacta depende de que el avatar LivLiv cargue correctamente. El micrófono depende de las funciones disponibles en Android WebView y todavía debe probarse en el teléfono.
