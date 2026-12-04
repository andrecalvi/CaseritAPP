# CaseritAPP · restaurantes de Cochabamba

Aplicación Android nativa en Kotlin, con catálogo, OpenStreetMap, carrito, pedidos y cuentas de cliente, dueño y administrador. Esta carpeta contiene un único proyecto Android y su servidor compartido.

## Versión 1.6 · pago con QR

- **El cliente elige cómo pagar al confirmar el pedido:** efectivo contra entrega o **pago con QR**.
- **El dueño publica la foto de su QR** desde *Mi negocio → Editar datos*. Mientras esté publicado, los clientes pueden pagar antes de pedir; si no hay QR, solo se ofrece efectivo.
- Quien paga por QR **sube la foto de su comprobante**; sin ella no puede confirmar el pedido.
- **El dueño acepta o rechaza el pedido** viendo ese comprobante. Al rechazar escribe el motivo, las porciones vuelven al menú y el cliente ve la explicación.
- Se quitó el botón de llamar al restaurante desde su ficha.

## Versión 1.5 · panel con pedidos

- **El administrador ya ve los pedidos de toda la plataforma**, con filtros por estado, cliente, dirección, platos y totales. Aceptarlos y despacharlos sigue siendo tarea de cada dueño.
- Los campos de contraseña vuelven a enmascararse.

## Versión 1.4 · PostgreSQL

- **Base de datos relacional.** Los datos dejan de vivir en un archivo JSON y pasan a PostgreSQL, con tablas, claves foráneas, índices y una vista por restaurante. El archivo sigue disponible como modo alterno.

## Versión 1.3 · interfaz nueva y comprobantes de pago

- **Interfaz rediseñada.** Paleta verde/terracota, tipografía de títulos, tarjetas con sombra, encabezados con degradado, filtros en fichas deslizables, barra inferior con pastilla de selección, estados vacíos ilustrados e iconos vectoriales propios.
- **Foto de portada del restaurante.** El dueño elige una imagen en *Mi negocio → Editar datos*. Se ve en Explorar, en la ficha del restaurante, en su panel y en la revisión del administrador.
- **Comprobante de pago como foto.** El dueño ya no envía solo una referencia escrita: sube la foto del comprobante en *Mi negocio → Afiliación*. Sin foto el envío queda bloqueado. El administrador ve la imagen junto a la referencia antes de aprobar o rechazar.
- **Conexión automática.** La app trae la dirección del servidor incluida, así que al encender la laptop cualquier celular con el APK ve el mismo catálogo sin escribir nada.

## Los tres tipos de usuario

| Rol | Qué puede hacer |
|---|---|
| **Cliente** | Explorar restaurantes publicados, filtrar, ver el menú con fotos, armar el carrito, elegir el punto de entrega en el mapa y seguir sus pedidos. Paga en efectivo contra entrega o por QR adjuntando su comprobante. |
| **Dueño** | Crear y editar su restaurante, portada, código QR de cobro, platos, precios, porciones y estado abierto/cerrado; aceptar o rechazar pedidos revisando el comprobante; despacharlos; subir el comprobante de afiliación. |
| **Administrador** | Panel con pendientes, gestión de usuarios, revisión de restaurantes, revisión de comprobantes de pago, seguimiento de todos los pedidos e historial de acciones. |

Correo del administrador: **admin@caserit.app**. Para crearlo, detén el servidor y ejecuta **crear-administrador.bat**: acepta ese correo (o indica otro) y elige una contraseña de 10 a 128 caracteres. Después inicia el servidor y entra desde el celular con esas credenciales. No existe una contraseña predeterminada ni escrita en el código. El registro público no permite crear administradores; las siguientes cuentas administrativas se crean desde el panel.

Para probar las pantallas sin servidor: en **Mi cuenta**, usa los perfiles locales y selecciona **Administración**. Es un perfil de prueba de ese celular, sin contraseña; no concede acceso al servidor.

## Base de datos

El servidor guarda todo en **PostgreSQL**, en la base `caserit`: 9 tablas relacionadas por claves foráneas (`users`, `businesses`, `products`, `payments`, `orders`, `order_lines`, `order_timeline`, `audit`, `notifications`) y **4 vistas por cada restaurante** que se crean, renombran y borran solas:

| Vista de ejemplo | Contenido |
|---|---|
| `v_la_caserita_info` | los datos de ese restaurante |
| `v_la_caserita_platos` | su menú |
| `v_la_caserita_pedidos` | sus pedidos |
| `v_la_caserita_pagos` | sus afiliaciones y comprobantes |

Los datos de conexión van en `server/data/db.properties` (carpeta ignorada por Git) o en las variables `CASERIT_DB_URL`, `CASERIT_DB_USER` y `CASERIT_DB_PASSWORD`. Al arrancar, el servidor crea la base si no existe, crea las tablas e índices que falten e **importa el `market.json` anterior** si las tablas están vacías, para no perder las cuentas ya creadas. Si no hay configuración de base de datos, vuelve solo al archivo JSON, que es el modo con el que corren las pruebas automáticas.

Las fotos de platos, portadas y comprobantes siguen siendo archivos JPEG en `server/data/images/`; en la base solo se guarda su ruta.

El detalle de cada tabla, sus campos, los índices, las vistas y consultas de ejemplo está en [BASE-DE-DATOS.md](BASE-DE-DATOS.md). El esquema exacto tal como queda creado está en [server/schema.sql](server/schema.sql).

Los diagramas de clases, el modelo entidad-relación y el flujo de una afiliación están en [DIAGRAMA-DE-CLASES.md](DIAGRAMA-DE-CLASES.md).

Sobre **Supabase**: serviría para que los celulares entren por Internet sin tener la laptop encendida, pero obliga a mover la autenticación y los permisos fuera de este servidor o a publicarlo en la nube. Con PostgreSQL local el límite sigue siendo que todo vive en una laptop dentro de tu Wi-Fi.

## Que todos vean lo mismo al encender el servidor

1. En la laptop, ejecuta **iniciar-servidor.bat**. La ventana imprime las direcciones IPv4 de la laptop; la del adaptador Wi-Fi es la que usan los celulares. Deja la ventana abierta.
2. Instala `app/build/outputs/apk/debug/app-debug.apk` en los celulares.
3. Al abrir la app, cada celular intenta conectarse solo a la dirección incluida en el APK. Si responde, ya ve el catálogo compartido; si no, muestra los datos de ejemplo de ese celular y el botón **Conectar servidor** en *Mi cuenta*.
4. La app consulta la API cada 5 segundos mientras está visible. Comparte precios, disponibilidad, fotos, portadas, estado abierto/cerrado y pedidos. Sin conexión, las ediciones no se dan por guardadas.

La dirección incluida está en `app/src/main/java/bo/caserit/nativeapp/ServerDefaults.kt`. Si la IP de la laptop cambia, edita esa línea y vuelve a compilar el APK; mientras tanto cada celular puede escribir la nueva dirección en *Mi cuenta → Cambiar servidor*. Si eliges **Usar datos locales**, ese celular deja de intentar la conexión automática.

Para acceder desde fuera del Wi-Fi se necesita una dirección HTTPS pública mediante proxy o túnel. La laptop debe seguir encendida y conectada. Esta entrega no configura el router ni publica la API en Internet.

## Afiliación y comprobantes

El pago gestionado es la **afiliación del restaurante**, con plan de **Bs 99 por 30 días**. El dueño realiza la transferencia por su cuenta, entra a *Mi negocio → Afiliación*, sube la foto del comprobante y escribe la referencia. El administrador abre *Pagos*, ve la imagen y registra aprobación o rechazo con una observación obligatoria. No se hacen cobros ni consultas bancarias automáticas. Los pedidos de comida siguen siendo de pago contra entrega.

Los restaurantes nuevos necesitan aprobación de sus datos **y** afiliación vigente para aparecer al público. Editar la información del restaurante vuelve a enviarla a revisión; cambiar un plato o el estado abierto/cerrado se refleja normalmente mientras el restaurante esté publicado. Los negocios con una vigencia anterior se conservan, incluidos los ejemplos locales con vigencia hasta 2099.

## Ejecutar en Android

Abre **esta carpeta** en Android Studio. Usa el JDK integrado, instala Android SDK 36 y Build Tools 36.0.0 y ejecuta el módulo **app**. Requiere Android 8 / API 26 o posterior.

```powershell
.\gradlew.bat :app:assembleDebug
```

APK: `app/build/outputs/apk/debug/app-debug.apk`. Es una compilación de desarrollo; la distribución release requiere tu firma.

## Qué puede hacer el dueño

- Crear y editar restaurantes de Cochabamba, indicando ubicación en OpenStreetMap.
- Elegir la foto de portada del restaurante, su código QR de cobro y la foto de cada plato.
- Abrir o cerrar el restaurante para recibir pedidos.
- Crear y editar platos con precio, categoría, descripción y porciones disponibles.
- Ocultar un plato del catálogo sin perder su registro.
- Subir el comprobante de afiliación y seguir su revisión.
- Aceptar o rechazar pedidos con un motivo, y registrar al repartidor al despacharlos.

Las fotos se eligen con el [selector de documentos de Android](https://developer.android.com/training/data-storage/shared/documents-files), sin pedir acceso general a la galería. Se reducen y se guardan en la API para que las vean los demás dispositivos.

## Cochabamba y OpenStreetMap

Explorar muestra solo restaurantes cuya ciudad sea Cochabamba y cuya ubicación pase una validación regional aproximada. Los marcadores corresponden al catálogo filtrado. El mapa parte de Cochabamba y permite desplazarse, ampliar y elegir ubicaciones de restaurante y entrega. Los registros anteriores de otras ciudades se conservan, pero no se publican en este catálogo. No se importan automáticamente negocios desde OpenStreetMap.

Los mosaicos se descargan por HTTPS y se guardan en caché. Las zonas sin caché necesitan Internet. Se mantiene la atribución visible y el enlace a OpenStreetMap. No incluye navegación por calles ni seguimiento GPS del repartidor.

## Datos y cuentas

Sin servidor disponible, la app permite probar perfiles y datos locales, guardados en `files/caserit_native_v1.json` mediante AtomicFile. Estos perfiles locales no son autenticación remota.

Al conectar, el servidor es la fuente compartida. Empieza vacío y conserva sus datos en `server/data/`. Las cuentas remotas usan correo, contraseña y sesiones independientes; el servidor comprueba la propiedad de los restaurantes. No se suben automáticamente los ejemplos locales ni los datos de otras apps.

El carrito es temporal. Las cuentas, restaurantes, platos, fotos y pedidos remotos sobreviven al reinicio del servidor; las sesiones requieren iniciar sesión otra vez. Consulta la guía del servidor para copias de seguridad y alcance del piloto.

## Estructura

| Archivo | Responsabilidad |
|---|---|
| `app/.../Market.kt` | Dominio compartido, permisos, validación, inventario, afiliaciones y pedidos |
| `app/.../ConnectedMarket.kt` | Conexión HTTP, sesiones, conexión automática y selección entre API y modo local |
| `app/.../ServerDefaults.kt` | Dirección del servidor incluida en el APK |
| `app/.../DishPhotos.kt` | Preparación, almacenamiento local y carga de fotos |
| `app/.../Palette.kt` | Colores del sistema de diseño |
| `app/.../UiComponents.kt` | Tarjetas, botones, fichas, insignias, formularios y barra de navegación |
| `app/.../UiIcon.kt` | Iconos vectoriales dibujados en código |
| `app/.../NativeUi.kt` | Base de las pantallas: insets, desplazamiento y diálogos |
| `app/.../MainActivity.kt` | Navegación, estado, pantallas de cliente y cuenta |
| `app/.../OwnerUi.kt` | Pantallas del dueño: negocio, platos y afiliación |
| `app/.../AdministrationUi.kt` | Panel, usuarios, pagos, restaurantes y auditoría |
| `app/.../MapActivity.kt`, `OsmMapView.kt`, `OsmTiles.kt` | Mapa y caché de OpenStreetMap |
| `server/src/main/kotlin/Server.kt` | API, autenticación, fotos y elección de almacenamiento |
| `server/src/main/kotlin/Database.kt` | Conexión a PostgreSQL, esquema, transacciones y vistas por restaurante |
| `server/src/main/kotlin/StateSchema.kt` | Definición de las tablas, columnas e índices |

## Verificación

```powershell
.\gradlew.bat :app:testDebugUnitTest :app:lintDebug :server:test :server:installDist
```

Las pruebas del servidor envían peticiones HTTP reales con distintas cuentas e incluyen competencia por la última porción, permisos, cambios del catálogo, fotos, portadas, comprobantes y reinicio. El detalle de la ejecución local y las comprobaciones pendientes se registra en [VERIFICACION.md](VERIFICACION.md).

Para entornos sin Maven se admite `-PjsonTestJar=C:/ruta/org.json.jar`, usado por pruebas y por el servidor JVM; Android utiliza su propia implementación JSON.
