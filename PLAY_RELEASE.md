# Publicar Caendar en Google Play

## 1. Crear la clave de subida

En PowerShell, desde la raiz del proyecto:

```powershell
keytool -genkeypair -v `
  -keystore release-upload-key.jks `
  -alias upload `
  -keyalg RSA `
  -keysize 2048 `
  -validity 10000
```

## 2. Crear `keystore.properties`

Duplica `keystore.properties.example` como `keystore.properties` y rellena tus datos reales:

```properties
storeFile=release-upload-key.jks
storePassword=TU_PASSWORD
keyAlias=upload
keyPassword=TU_PASSWORD
```

`keystore.properties` y el fichero `.jks` no se suben al repositorio.

## 3. Generar el Android App Bundle

```powershell
.\gradlew.bat bundleRelease
```

El bundle se genera en:

```text
app\build\outputs\bundle\release\app-release.aab
```

## 4. Subir a Play Console

Sube el `.aab` al track que corresponda:

- `Internal testing` para prueba rapida
- `Closed testing` si necesitas testers
- `Production` cuando ya este listo

## 5. Antes de subir

Revisa estos puntos:

- Icono y nombre final de la app
- Permisos de calendario explicados en la politica de privacidad
- Capturas de pantalla
- Descripcion corta y larga
- Data safety
- Content rating
- Cuenta de desarrollador verificada

## 6. Comando util para revisar que compila

```powershell
.\gradlew.bat assembleRelease
```
