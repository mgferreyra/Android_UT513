# SOTEC UT513A — app Android (guía para Claude Code)

App mínima que lee el megóhmetro **UNI-T UT513A** por USB OTG y envía las tramas a Odoo
(módulo `sotec_ut513`). Sin dependencias externas: SDK de Android + stdlib de Kotlin.

## Archivos

| Archivo | Qué hace |
|---|---|
| `Ut513UsbReader.kt` | USB host: abre el CH9325 (VID 0x1A86, PID 0xE008), HID SET_REPORT para 2400 bps, lee reportes de 8 bytes (byte0 = 0xF0\|n), arma tramas por CR LF, entrega solo las de 22 bytes |
| `Ut513Protocol.kt` | Decodificador espejo de `sotec_ut513/lib/protocol.py` (solo para mostrar en pantalla; Odoo re-decodifica) |
| `OdooUploader.kt` | Cola + POST `/sotec_ut513/api/frames` cada ~1 s, header `X-UT513-Token`, reintentos con backoff, deduplica tramas repetidas en reposo (keep-alive cada 5 s) |
| `MainActivity.kt` | UI programática (sin XML ni AndroidX): valor grande, tensión, cronómetro, estado, config URL/token |
| `app/src/test/.../Ut513ProtocolTest.kt` | Tramas reales; deben coincidir con `sample_frames.py` del módulo |

## Compilar

- **GitHub**: subir este directorio a un repo → Actions → "Build APK" → descargar el artefacto.
- **Local**: Android Studio (abrir la carpeta) o `gradle assembleDebug` con Android SDK 34 y JDK 17.
  No hay gradle wrapper commiteado: `gradle wrapper --gradle-version 8.7` lo genera.

## Contrato con Odoo (no romper)

```
GET  {url}/sotec_ut513/api/ping        X-UT513-Token: <token>   -> {"ok":true,"device":"..."}
POST {url}/sotec_ut513/api/frames      X-UT513-Token: <token>
     {"app":"SOTEC UT513A 1.0.0 / Android 14","frames":[{"t":<epoch ms>,"hex":"AA BB ... 0D 0A"}]}
```
Se envían tramas **crudas**; Odoo es la fuente de verdad de la decodificación.

## Mejoras posibles (pedir confirmación antes)

1. Servicio en primer plano (foreground service) para seguir enviando con la pantalla apagada.
2. Persistir la cola en disco (hoy está en memoria: si se cierra la app sin red, se pierde lo no enviado).
3. Selección de OT / equipo ensayado desde la app (requiere endpoint nuevo en Odoo que liste OT).
4. Escaneo de QR del equipo ensayado y envío junto con las tramas.
5. Firma del APK release (keystore de SOTEC) y distribución.

## Notas de hardware

- La tablet debe soportar USB host (OTG). Adaptador USB-C/micro-USB OTG → cable UT-D del UT513A.
- Si Android no entrega datos por `bulkTransfer` en el endpoint interrupt en algún equipo,
  cambiar a `UsbRequest.queue()/requestWait()`.
- `claimInterface(intf, true)` desacopla el driver HID del kernel; necesario en la mayoría de tablets.
