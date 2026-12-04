# Verificación · Caserit 1.6

Fecha: 26 de noviembre de 2026.

## Resultado automatizado

Se ejecutaron las tareas `:app:assembleDebug`, `:app:testDebugUnitTest`, `:app:lintDebug`, `:server:test` y `:server:installDist`.

- **45 pruebas correctas:** 26 de dominio, 4 de proyección de mapas, 2 de importes/fotos, 10 pruebas HTTP del servidor y 3 pruebas de persistencia en PostgreSQL.
- Las 3 pruebas de PostgreSQL se **omiten solas** si no se define `CASERIT_TEST_DB_URL`; sin esa variable el resultado es 42 pruebas correctas y 3 omitidas. Se ejecutaron contra la base `caserit_test` de PostgreSQL 18.4.
- Esas pruebas recorren el flujo completo (alta de administrador, dueño y cliente, restaurante, comprobante, aprobación, plato y pedido con despacho y confirmación), cierran la conexión, vuelven a abrir la base y comprueban que las filas, las líneas del pedido, el historial de estados, el stock descontado y la vigencia de la afiliación siguen ahí. También verifican que editar un registro actualiza su fila en vez de duplicarla, que las vistas por restaurante siguen al nombre del negocio y que vaciar el estado deja todas las tablas y vistas limpias.
- Android lint: **0 errores, 3 advertencias**. Las advertencias pendientes se refieren a la biblioteca EXIF, a una futura actualización del SDK y a textos sin recursos de traducción.

APK: `app/build/outputs/apk/debug/app-debug.apk`, versión `1.3.0` (código 4), con la dirección del servidor `10.2.12.47`, paquete `bo.caserit.nativeapp`.

Servidor ejecutable: `server/build/install/server/`, ahora con el driver `postgresql-42.7.15.jar` incluido.

## Prueba manual contra PostgreSQL

Con el servidor apuntando a la base `caserit` se recorrió el flujo real por HTTP, con fotos JPEG verdaderas:

1. Registro de la dueña, creación del restaurante *La Caserita* y subida del comprobante.
2. Envío de la afiliación, y aprobación del pago y del restaurante desde la cuenta del administrador.
3. Publicación de un plato con foto.
4. Registro del cliente, pedido de dos porciones, aceptación, despacho con repartidor y confirmación de recepción.

Resultado comprobado con `psql`: las 9 tablas quedaron pobladas (1 restaurante, 1 plato, 1 pago aprobado, 1 pedido con su línea y sus 3 cambios de estado, 3 usuarios, 10 entradas de auditoría y 6 avisos), el stock bajó de 20 a 18 y se crearon las 4 vistas `v_la_caserita_*`. El catálogo público de la API devolvió ese restaurante y ese plato.

También se comprobó que al arrancar por primera vez contra la base vacía el servidor **importó** el `market.json` anterior con la cuenta de administrador ya creada, sin pedir volver a crearla.

## Pago con QR

Las pruebas nuevas cubren el flujo completo: un pedido por QR se rechaza si el restaurante no publicó su código o si falta el comprobante, se acepta cuando ambos están, y el rechazo del dueño devuelve las porciones al menú y deja el motivo visible para el cliente. En el dominio son 3 pruebas y en el servidor 1 prueba HTTP que además comprueba que un cliente puede subir su comprobante, que una ruta de imagen inventada se rechaza y que solo el dueño puede rechazar el pedido.

Verificado también contra la base `caserit` con fotos reales: QR publicado en *Sabor del Valle*, dos pedidos pagados por QR, uno aceptado y otro rechazado, con el stock pasando de 23 a 21 (se devolvió la porción del rechazado).

En el celular se comprobó la ficha del restaurante sin el botón de llamar y con la insignia *Acepta pago por QR*, y el carrito mostrando el selector de forma de pago, el código QR del restaurante y el bloqueo de *Confirmar pedido* mientras no se sube el comprobante.

## Datos de prueba cargados

Para poder mostrar el panel con contenido se cargaron por la API, contra la base `caserit`: 2 dueños, 4 clientes, 3 restaurantes (2 publicados y 1 pendiente de revisión con su comprobante sin revisar), 9 platos y 10 pedidos repartidos en los cuatro estados (por aceptar, recibido, en camino y entregado), con repartidor asignado en los despachados. Todo quedó verificado con `psql`.

## Comprobación en un celular real

En la versión 1.3 se instaló el APK en un teléfono Android por USB y se recorrieron Explorar, Mi cuenta, el panel del dueño, Afiliación y la pantalla del comprobante, sin errores ni cierres inesperados. También se verificó la conexión automática: con el servidor encendido, la app mostró *"Conectado · actualización automática"* y la dirección de la laptop.

En la versión 1.5, ya sobre PostgreSQL y en la red WIFI-EMI, se verificó en el teléfono: conexión automática, catálogo con los 2 restaurantes publicados, inicio de sesión del administrador y la pantalla **Pedidos de la plataforma** mostrando los 10 pedidos con cliente, dirección, platos y totales. También se corrigió que el campo de contraseña mostraba el texto en claro: ahora se enmascara.

Para que los celulares alcancen la laptop hubo que corregir el firewall de Windows: la red estaba clasificada como **Pública** y existían reglas de **bloqueo** explícitas para el `java.exe` de Android Studio. Se agregó una regla que permite TCP 8080 solo desde la subred local y se desactivaron esas dos reglas de bloqueo.

## Pendiente en dispositivos reales

1. Elegir una foto real desde el selector del celular para plato, portada y comprobante.
2. Revisión del comprobante desde la cuenta de administrador en el teléfono, con aprobación y rechazo.
3. Dos teléfonos conectados a la misma API: cambios del menú, estado abierto/cerrado, pedidos y pérdida/recuperación de Wi-Fi.
4. Selección de puntos en OpenStreetMap con conexión real a los mosaicos.
5. Pantalla pequeña, texto grande y teclado abierto en los formularios largos.

No se configuró ni verificó acceso por Internet público. El APK sigue siendo de desarrollo; una distribución release requiere una firma propia.

## Reproducir

```powershell
.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest :app:lintDebug :server:test :server:installDist
```

Para incluir las pruebas de PostgreSQL, antes de ejecutar:

```powershell
$env:CASERIT_TEST_DB_URL = 'jdbc:postgresql://127.0.0.1:5432/caserit_test'
$env:CASERIT_TEST_DB_USER = 'postgres'
$env:CASERIT_TEST_DB_PASSWORD = 'tu-contraseña'
```

La compilación necesita descargar `org.postgresql:postgresql:42.7.15` la primera vez; después puede volver a trabajar sin conexión. En este entorno se usó Gradle 9.3.1, el JDK de Android Studio, `GRADLE_USER_HOME` y `ANDROID_USER_HOME` dentro del proyecto y `GRADLE_RO_DEP_CACHE` apuntando a `C:/Users/andre/.gradle/caches`. La guía de conexión está en [server/README.md](server/README.md).
