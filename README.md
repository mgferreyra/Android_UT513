# SOTEC · UT513A Android

App Android (Kotlin) que lee el megóhmetro UNI-T UT513A por USB OTG (cable CH9325, VID 0x1A86 / PID 0xE008) y envía las tramas a Odoo 17 (módulo `sotec_ut513`, endpoint `/sotec_ut513/api/frames`).

El APK se compila con GitHub Actions (workflow **Build APK**) y queda como artefacto `sotec-ut513a-apk`. Detalles en `CLAUDE.md`.
