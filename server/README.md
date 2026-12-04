# API Caserit en la laptop

El servidor comparte restaurantes, platos, fotos, cuentas y pedidos. Usa el mismo dominio Kotlin que Android; valida las operaciones en el servidor y guarda los cambios antes de responder. No depende de servicios de pago. Persiste en **PostgreSQL** (base `caserit`) cuando hay configuración de base de datos, y en `server/data/market.json` con escritura atómica cuando no la hay. El detalle del esquema está en [BASE-DE-DATOS.md](../BASE-DE-DATOS.md).

## Probar con dos celulares en el mismo Wi-Fi

Antes del primer uso, ejecuta **crear-administrador.bat** con el servidor detenido. Elige el correo (por defecto `admin@caserit.app`) y una contraseña de 10 a 128 caracteres. La contraseña no se muestra ni se incluye en archivos de configuración. Solo permite crear el primer administrador; si ya existe uno, no lo reemplaza. Si ese correo ya pertenece a otra cuenta, elige otro correo.

1. En la raíz del proyecto, ejecuta **iniciar-servidor.bat**. Deja abierta la ventana. Necesita Java 17 o posterior; el lanzador detecta el Java de Android Studio. Si falta la distribución compilada, intenta construirla con Gradle.
2. Ejecuta `ipconfig` en la laptop y busca la dirección IPv4 del adaptador Wi-Fi, por ejemplo `192.168.1.25`.
3. Si Windows pregunta por el firewall, permite Java en **redes privadas**. Los celulares deben poder acceder al puerto TCP 8080 de la laptop; algunas redes de invitados aíslan los dispositivos.
4. Instala `app/build/outputs/apk/debug/app-debug.apk` en ambos celulares.
5. El APK ya trae una dirección por defecto (`app/src/main/java/bo/caserit/nativeapp/ServerDefaults.kt`) e intenta conectarse solo al abrirse. Si tu IP es otra, abre en cada celular **Mi cuenta → Conectar servidor** y escribe `http://192.168.1.25:8080`, reemplazando la IP. Si ya estaba conectado, el botón se llama **Cambiar servidor**. En el emulador Android de esa laptop usa `http://10.0.2.2:8080`.
6. Pulsa **Crear una cuenta nueva**, marca **Soy dueño de un restaurante** y completa el registro en un celular. En **Mi negocio**, crea un restaurante de Cochabamba, agrega platos y elige fotos del celular. Guarda cada formulario.
7. Como dueño, sube la foto del comprobante y la referencia desde **Mi negocio → Afiliación**. Como administrador, entra con la cuenta creada en la laptop, abre **Pagos**, mira el comprobante y registra tu decisión; revisa también el restaurante. Ambos deben estar aprobados, con afiliación vigente, para que el restaurante nuevo se publique.
8. Crea una cuenta de cliente en el otro celular. En Explorar aparecerá el restaurante publicado. Modifica un precio, oculta un plato o cierra el restaurante desde la cuenta del dueño: el catálogo del cliente se consulta cada 5 segundos mientras la app está visible.

El servidor inicia con una base vacía. Los ejemplos y perfiles locales no se convierten en cuentas remotas ni se suben automáticamente. Las cuentas remotas usan correo y contraseña; no se puede escoger la identidad de otra persona desde una lista.

El carrito mantiene los precios que se mostraron al cliente; **Actualizar precios y disponibilidad** permite revisarlos. Si cambian antes de confirmar, el servidor rechaza el pedido hasta que se actualice. Los pedidos descuentan stock de forma serial y los reintentos con el mismo identificador no duplican el descuento. El dueño puede aceptar y despachar; el cliente puede confirmar la recepción.

## Datos y funcionamiento

- `server/data/db.properties`: URL, usuario y contraseña de PostgreSQL. Si falta, el servidor usa el archivo JSON. Esta carpeta está ignorada por Git, así que la contraseña no se publica.
- **PostgreSQL**, base `caserit`: 9 tablas con claves foráneas y 4 vistas por restaurante. El servidor crea la base, las tablas y los índices que falten al arrancar, y la primera vez importa el `market.json` anterior si lo encuentra.
- `server/data/market.json`: almacenamiento alterno cuando no hay base de datos configurada. En ambos modos las contraseñas se derivan con PBKDF2 y sal individual; nunca se entregan hashes ni listas de cuentas por la API.
- `server/data/images/`: fotos JPEG compartidas: platos, portadas de restaurante y comprobantes de pago. Android reduce las fotos antes de enviarlas; el servidor verifica tamaño y contenido y elimina metadatos al reescribirlas. Las imágenes se sirven por una ruta pública con nombre aleatorio; para un piloto es suficiente, pero no las trates como documentos secretos.
- `server/data/server.lock`: evita abrir dos servidores contra la misma base.
- Las sesiones duran hasta siete días y se invalidan al reiniciar el servidor: las cuentas permanecen y solo hay que iniciar sesión otra vez.
- Para respaldar: con PostgreSQL usa `pg_dump -U postgres -d caserit > respaldo.sql` y copia además `server/data/images/`, que contiene las fotos. Con el modo archivo, copia **toda** la carpeta `server/data` con el servidor detenido. No publiques esa carpeta en Git ni la borres para actualizar el programa.
- Los restaurantes nuevos se publican después de aprobar sus datos y el pago de afiliación (Bs 99 por 30 días). Guardar cambios en sus datos solicita una nueva revisión; no borra la vigencia previamente adquirida. Se conservan las vigencias de las versiones anteriores. Solo se admiten restaurantes con ciudad Cochabamba y coordenadas dentro del área regional validada. Esa validación aproximada no es un límite cartográfico oficial ni una zona de reparto.
- Enviar una afiliación exige la foto del comprobante; el servidor comprueba que la imagen se haya subido antes por esa cuenta. La aprobación/rechazo es manual, requiere una observación y queda asociada al administrador que la realiza. No hay cobros ni verificación bancaria automática. Revisiones repetidas o simultáneas no duplican días de afiliación; los pagos rechazados permanecen en el historial.
- **Usuarios** permite crear cuentas, editar nombre/correo, establecer una nueva contraseña y desactivar/reactivar. El rol de una cuenta existente se conserva para no romper sus restaurantes y pedidos. Un administrador no puede desactivarse a sí mismo. Cambiar correo/contraseña o desactivar una cuenta invalida sus sesiones; reactivarla exige volver a iniciar sesión. Los hashes nunca salen por la API.
- Si falla la conexión, la app conserva la vista que tenía y muestra que no está sincronizada. No afirma que una edición se guardó si la API no la confirmó. No hay sincronización de ediciones sin conexión.
- Las fotos que se suben y luego se descartan en un formulario permanecen en el servidor. Aún no hay limpieza automática de archivos sin uso.

## Usuarios fuera de tu Wi-Fi

Una IP `192.168.x.x` solo sirve dentro de tu red. Para conectar por datos móviles necesitas una dirección pública **HTTPS** que llegue a esta API mediante un proxy o túnel. La laptop debe permanecer encendida, conectada y sin suspensión. No se ha configurado acceso público, DNS, router ni firewall automáticamente.

Una opción es ejecutar Caddy delante de la API con un dominio que apunte a tu conexión:

```text
api.tu-dominio.com {
    reverse_proxy 127.0.0.1:8080
}
```

En ese caso inicia la API con `CASERIT_HOST=127.0.0.1`, configura el dominio y la entrada HTTPS del proxy y usa `https://api.tu-dominio.com` en los celulares. Caddy documenta los requisitos de DNS y puertos en su [guía oficial de proxy HTTPS](https://caddyserver.com/docs/quick-starts/reverse-proxy). Si tu proveedor usa CGNAT, un túnel o un servidor alojado evita depender de abrir puertos del router.

HTTP se ofrece para pruebas en una red local de confianza: allí las credenciales y los datos viajan sin cifrar. Para usuarios por Internet usa HTTPS. La app rechaza direcciones HTTP públicas y no sigue redirecciones al enviar credenciales. Esta entrega es una base funcional para un piloto; una operación pública sostenida necesita respaldo, supervisión, límites de almacenamiento y recuperación de cuentas.

## Compilar y ejecutar

Desde la raíz:

```powershell
.\gradlew.bat :server:test :server:installDist :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
.\iniciar-servidor.bat
```

Para otra carpeta, puerto o interfaz de escucha, ejecuta directamente la distribución:

```powershell
$env:CASERIT_DATA = 'D:/CaseritDatos'
$env:CASERIT_PORT = '8080'
$env:CASERIT_HOST = '127.0.0.1'
.\server\build\install\server\bin\server.bat
```

## Rutas

| Método y ruta | Función |
|---|---|
| GET `/health` | Identificación y versión del servidor |
| GET `/api/state` | Catálogo público y datos privados de la sesión |
| POST `/api/register` | Crear cuenta de cliente o dueño |
| POST `/api/login`, `/api/logout` | Iniciar o cerrar sesión |
| POST `/api/admin/users` | Crear/editar usuarios; requiere sesión de administrador. Contraseña opcional solo al editar |
| POST `/api/action` | Operación de dominio `{command, args}` |
| POST `/api/images` | Subir imagen (plato, portada o comprobante), solo dueños; máximo 2 MiB, 1600 × 1600 |
| GET `/images/{id}.jpg` | Foto pública del catálogo |

Las operaciones autenticadas usan `Authorization: Bearer ...`. Los formularios de la app ya aplican ese protocolo. Las pruebas HTTP ejercitan publicación, aislamiento entre cuentas, concurrencia de pedidos, fotos y persistencia tras reiniciar.

Las acciones administrativas de `/api/action` son `reviewPayment`, `reviewBusiness`, `suspendBusiness` y `setUserDisabled`. El dueño usa `submitPayment`. Todos los permisos se comprueban en el servidor, además de la navegación de la app. La creación inicial del administrador no tiene una ruta HTTP pública.
