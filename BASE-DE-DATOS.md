# Base de datos de Caserit

El servidor guarda todo en **PostgreSQL**, en la base `caserit`: **9 tablas** relacionadas por claves foráneas, más **4 vistas por cada restaurante** que se crean y se borran solas.

Las fotos (platos, portadas y comprobantes) no se guardan dentro de la base: los archivos JPEG viven en `server/data/images/` y en la tabla solo queda su ruta. El esquema exacto, tal como está creado, se puede consultar en [`server/schema.sql`](server/schema.sql).

## Configuración

El servidor lee los datos de conexión de `server/data/db.properties` (esa carpeta está fuera de Git, así que la contraseña no se publica):

```properties
url=jdbc:postgresql://127.0.0.1:5432/caserit
user=postgres
password=tu-contraseña
```

También se pueden usar las variables de entorno `CASERIT_DB_URL`, `CASERIT_DB_USER` y `CASERIT_DB_PASSWORD`, que tienen prioridad. **Si no hay ninguna de las dos cosas, el servidor vuelve solo al archivo JSON** (`server/data/market.json`), que es el modo con el que funcionan las pruebas automáticas.

Al arrancar, el servidor:

1. Crea la base `caserit` si no existe.
2. Crea las tablas, los índices y las restricciones que falten (`CREATE TABLE IF NOT EXISTS`).
3. Si las tablas están vacías y existe un `market.json` anterior, **importa esos datos** para no perder las cuentas ya creadas.

La ventana del servidor indica qué está usando: `datos: PostgreSQL · base caserit`.

## Convenciones del esquema

- **Claves primarias:** `id TEXT`, un UUID v4. No hay autoincremento, así el celular y el servidor pueden generar ids sin coordinarse.
- **Dinero:** enteros en **centavos** (`price_cents = 2800` es Bs 28.00). Nunca decimales, para no perder centavos al redondear.
- **Fechas:** `TIMESTAMPTZ` en UTC. PostgreSQL guarda microsegundos, así que al releer se pierde el último dígito de los nanosegundos; no afecta a ninguna comparación de la aplicación.
- **Columna `ord`:** posición del registro dentro de su colección. Conserva el orden en que la app muestra las listas (los pagos, pedidos, avisos y la auditoría se muestran del más nuevo al más viejo).
- **Claves foráneas:** todas son `DEFERRABLE INITIALLY DEFERRED`, de modo que una misma transacción puede insertar padres e hijos en cualquier orden.
- **Booleanos:** `is_open`, `is_read` y `active` llevan prefijo o nombre propio para no chocar con palabras reservadas de SQL.

La columna **campo JSON** indica cómo se llama ese dato en la API y en la app.

## users

Las tres clases de usuario viven en la misma tabla, separadas por `role`.

| Columna | Tipo | Campo JSON | Reglas |
|---|---|---|---|
| `id` | TEXT | `id` | PK |
| `name` | TEXT | `name` | 3 a 120 caracteres |
| `email` | TEXT | `email` | **UNIQUE**, minúsculas, formato de correo |
| `role` | TEXT | `role` | `CHECK (role IN ('client','owner','admin'))` |
| `credential` | TEXT | `credential` | hash PBKDF2-SHA256 con sal propia (`sal:hash` en Base64). **Nunca sale por la API** |
| `disabled` | BOOLEAN | `disabled` | cuenta desactivada por el administrador |
| `auth_version` | BIGINT | `authVersion` | sube al cambiar correo/contraseña o al desactivar; invalida las sesiones abiertas |
| `ord` | INTEGER | — | orden de alta |

## businesses

| Columna | Tipo | Campo JSON | Reglas |
|---|---|---|---|
| `id` | TEXT | `id` | PK |
| `owner_id` | TEXT | `ownerId` | → `users(id)` |
| `name` | TEXT | `name` | 3 a 100 |
| `type` | TEXT | `type` | debe ser `Restaurante` para publicarse |
| `category` | TEXT | `category` | tipo de comida, 2 a 60 |
| `description` | TEXT | `description` | 10 a 2000 |
| `address` | TEXT | `address` | 5 a 300 |
| `city` | TEXT | `city` | debe ser `Cochabamba` para publicarse |
| `zone` | TEXT | `zone` | 2 a 80 |
| `hours` | TEXT | `hours` | 3 a 150 |
| `phone` | TEXT | `phone` | celular boliviano `(+591)?[67]` + 7 dígitos |
| `lat`, `lng` | DOUBLE PRECISION | `location.lat/lng` | dentro del área de Cochabamba |
| `shipping_cents` | BIGINT | `shipping` | 0 a 100000 |
| `is_open` | BOOLEAN | `open` | abierto para recibir pedidos |
| `approved` | BOOLEAN | `approved` | datos aprobados; **vuelve a `false` cada vez que el dueño los edita** |
| `suspended` | BOOLEAN | `suspended` | suspendido por el administrador |
| `owner_disabled` | BOOLEAN | `ownerDisabled` | se activa al desactivar la cuenta del dueño |
| `paid_until` | TIMESTAMPTZ | `paidUntil` | vigencia de la afiliación; `NULL` si nunca pagó |
| `review_note` | TEXT | `reviewNote` | observación de la última revisión |
| `image` | TEXT | `image` | ruta de la foto de portada |
| `qr` | TEXT | `qr` | ruta de la foto del código QR de cobro; si está vacía el restaurante solo acepta efectivo |
| `created_at` | TIMESTAMPTZ | `createdAt` | alta del restaurante |
| `ord` | INTEGER | — | orden de alta |

Un restaurante aparece al público solo si tiene ciudad y coordenadas válidas **y** `approved` **y** no `suspended` **y** no `owner_disabled` **y** `paid_until` en el futuro.

## products

| Columna | Tipo | Campo JSON | Reglas |
|---|---|---|---|
| `id` | TEXT | `id` | PK |
| `business_id` | TEXT | `businessId` | → `businesses(id)` `ON DELETE CASCADE` |
| `name` | TEXT | `name` | 2 a 120 |
| `category` | TEXT | `category` | agrupa el menú |
| `description` | TEXT | `description` | 0 a 1000 |
| `price_cents` | BIGINT | `price` | 1 a 100000000 |
| `stock` | BIGINT | `stock` | porciones disponibles, 0 a 1000000 |
| `active` | BOOLEAN | `active` | visible en el catálogo |
| `image` | TEXT | `image` | ruta de la foto del plato |
| `ord` | INTEGER | — | orden dentro del menú |

## payments

Afiliaciones del restaurante (Bs 99 por 30 días). **No** son los pedidos de comida, que se pagan contra entrega.

| Columna | Tipo | Campo JSON | Reglas |
|---|---|---|---|
| `id` | TEXT | `id` | PK |
| `business_id` | TEXT | `businessId` | → `businesses(id)` `ON DELETE CASCADE` |
| `request_id` | TEXT | `requestId` | evita duplicar el pago si se reintenta el envío |
| `reference` | TEXT | `reference` | referencia de la transferencia, 4 a 120 |
| `receipt` | TEXT | `receipt` | **obligatorio**: ruta de la foto del comprobante |
| `amount_cents` | BIGINT | `amount` | lo fija el servidor en `9900` |
| `days` | BIGINT | `days` | lo fija el servidor en `30` |
| `status` | TEXT | `status` | `CHECK (status IN ('pending','approved','rejected'))` |
| `note` | TEXT | `note` | observación obligatoria del administrador, 3 a 500 |
| `created_at` | TIMESTAMPTZ | `at` | envío del comprobante |
| `reviewed_at` | TIMESTAMPTZ | `reviewedAt` | fecha de la revisión |
| `reviewer_id` | TEXT | `reviewerId` | → `users(id)`, administrador que revisó |
| `reviewer_name` | TEXT | `reviewerName` | nombre guardado al momento de revisar |
| `ord` | INTEGER | — | más nuevo primero |

Al aprobar, `paid_until` del restaurante se extiende 30 días desde la fecha mayor entre su vigencia actual y hoy.

## orders

| Columna | Tipo | Campo JSON | Reglas |
|---|---|---|---|
| `id` | TEXT | `id` | PK |
| `request_id` | TEXT | `requestId` | evita pedidos duplicados por reintento |
| `customer_id` | TEXT | `customerId` | → `users(id)` |
| `business_id` | TEXT | `businessId` | → `businesses(id)` |
| `business_name` | TEXT | `businessName` | copia del nombre al momento del pedido |
| `customer` | TEXT | `customer` | quien recibe |
| `phone` | TEXT | `phone` | celular de contacto |
| `address` | TEXT | `address` | 8 a 300 |
| `notes` | TEXT | `notes` | indicaciones, 0 a 500 |
| `lat`, `lng` | DOUBLE PRECISION | `location.lat/lng` | punto de entrega |
| `shipping_cents` | BIGINT | `shipping` | copiado del restaurante |
| `total_cents` | BIGINT | `total` | lo calcula el servidor |
| `status` | TEXT | `status` | `NULL` (registrado) → `received` → `onWay` → `delivered`, o `rejected` si el dueño lo rechaza |
| `driver_name`, `driver_phone` | TEXT | `driver.name/phone` | se llenan al despachar |
| `payment_method` | TEXT | `paymentMethod` | `cash_on_delivery` o `qr` |
| `payment_receipt` | TEXT | `paymentReceipt` | ruta de la foto del comprobante; obligatoria cuando se paga por QR |
| `review_note` | TEXT | `reviewNote` | motivo que escribe el dueño al rechazar el pedido |
| `created_at` | TIMESTAMPTZ | `createdAt` | fecha del pedido |
| `ord` | INTEGER | — | más nuevo primero |

## order_lines

Los platos de cada pedido. En el JSON van anidados dentro del pedido (`lines`); en SQL son su propia tabla.

| Columna | Tipo | Campo JSON | Reglas |
|---|---|---|---|
| `order_id` | TEXT | — | → `orders(id)` `ON DELETE CASCADE`, parte de la PK |
| `ord` | INTEGER | — | posición dentro del pedido, parte de la PK |
| `product_id` | TEXT | `productId` | → `products(id)` |
| `name` | TEXT | `name` | nombre del plato al momento de pedir |
| `unit_price_cents` | BIGINT | `unitPrice` | precio que vio el cliente |
| `quantity` | BIGINT | `quantity` | 1 a 1000 |

El servidor rechaza el pedido si `unit_price_cents` ya no coincide con el precio actual, y descuenta `products.stock` en la misma transacción para que dos clientes no compren la última porción. Si el dueño rechaza el pedido, esas porciones se devuelven al menú.

## order_timeline

| Columna | Tipo | Campo JSON | Reglas |
|---|---|---|---|
| `order_id` | TEXT | — | → `orders(id)` `ON DELETE CASCADE`, parte de la PK |
| `ord` | INTEGER | — | orden del cambio, parte de la PK |
| `status` | TEXT | `status` | estado al que pasó el pedido |
| `at` | TIMESTAMPTZ | `at` | cuándo cambió |

## audit

| Columna | Tipo | Campo JSON | Descripción |
|---|---|---|---|
| `id` | TEXT | `id` | PK |
| `actor_id` | TEXT | `actorId` | → `users(id)`, quién hizo la acción |
| `actor_name` | TEXT | `actorName` | nombre al momento de la acción |
| `action` | TEXT | `action` | `saveBusiness`, `saveProduct`, `submitPayment`, `reviewPayment`, `reviewBusiness`, `suspendBusiness`, `createUser`, `updateUser`, `setUserDisabled`, `bootstrapAdmin`, `placeOrder`, `receiveOrder`, `rejectOrder`, `dispatchOrder`, `confirmOrder` |
| `resource` | TEXT | `resource` | id del registro afectado |
| `detail` | TEXT | `detail` | descripción corta |
| `at` | TIMESTAMPTZ | `at` | fecha |
| `ord` | INTEGER | — | más nuevo primero |

## notifications

| Columna | Tipo | Campo JSON | Descripción |
|---|---|---|---|
| `id` | TEXT | `id` | PK |
| `user_id` | TEXT | `userId` | → `users(id)` `ON DELETE CASCADE` |
| `message` | TEXT | `message` | aviso mostrado en la app |
| `at` | TIMESTAMPTZ | `at` | fecha |
| `is_read` | BOOLEAN | `read` | leído |
| `ord` | INTEGER | — | más nuevo primero |

## Vistas: cada restaurante con sus propias tablas

Cada vez que se crea, se renombra o se borra un restaurante, el servidor sincroniza cuatro vistas con su nombre. Para *La Caserita* quedan así:

| Vista | Contenido |
|---|---|
| `v_la_caserita_info` | la fila de ese restaurante en `businesses` |
| `v_la_caserita_platos` | sus platos |
| `v_la_caserita_pedidos` | sus pedidos |
| `v_la_caserita_pagos` | sus afiliaciones y comprobantes |

El nombre sale del nombre del restaurante sin tildes ni espacios; si dos restaurantes coincidieran, al segundo se le agregan 6 caracteres de su id. Las vistas son de solo lectura y no duplican datos: son una ventana sobre las tablas, así que siempre están al día y no hay riesgo de que se desincronicen.

```sql
SELECT name, price_cents, stock FROM v_la_caserita_platos WHERE active;
SELECT customer, status, total_cents FROM v_la_caserita_pedidos ORDER BY created_at DESC;
```

## Restricciones con nombre

Las validaciones de valores permitidos viven en restricciones con nombre propio, que el servidor vuelve a crear en cada arranque para que la base siempre coincida con el código:

```sql
ALTER TABLE users    ADD CONSTRAINT users_role_valid      CHECK (role IN ('client', 'owner', 'admin'));
ALTER TABLE payments ADD CONSTRAINT payments_status_valid CHECK (status IN ('pending', 'approved', 'rejected'));
ALTER TABLE orders   ADD CONSTRAINT orders_status_valid   CHECK (status IS NULL OR status IN ('received', 'onWay', 'delivered', 'rejected'));
ALTER TABLE orders   ADD CONSTRAINT orders_payment_valid  CHECK (payment_method IN ('cash_on_delivery', 'qr'));
```

Al arrancar, el servidor también ejecuta `ALTER TABLE ... ADD COLUMN IF NOT EXISTS` por cada columna del esquema, así que una base creada con una versión anterior se actualiza sola sin perder datos.

## Índices y restricciones

```sql
CREATE INDEX businesses_owner      ON businesses (owner_id);
CREATE INDEX products_business     ON products (business_id);
CREATE INDEX payments_business     ON payments (business_id);
CREATE INDEX orders_business       ON orders (business_id);
CREATE INDEX orders_customer       ON orders (customer_id);
CREATE INDEX notifications_user    ON notifications (user_id);

CREATE UNIQUE INDEX payments_una_pendiente ON payments (business_id) WHERE status = 'pending';
CREATE UNIQUE INDEX payments_solicitud     ON payments (business_id, request_id);
CREATE UNIQUE INDEX orders_solicitud       ON orders (customer_id, request_id);
```

`payments_una_pendiente` es un índice único parcial: garantiza en la propia base que un restaurante no pueda tener dos afiliaciones pendientes de revisión al mismo tiempo. Los otros dos impiden que un reintento de la app duplique un pago o un pedido.

## Consultas de ejemplo

Hay 15 consultas listas para pegar en pgAdmin en [`server/consultas.sql`](server/consultas.sql): usuarios, clientes con sus pedidos, dueños con sus restaurantes, detalle de pedidos, ventas por restaurante, platos más pedidos, comprobantes, menús, auditoría y avisos. Estas son algunas:

```sql
-- Catálogo publicado, como lo ve un cliente
SELECT b.name, b.zone, b.shipping_cents, count(p.id) AS platos
FROM businesses b LEFT JOIN products p ON p.business_id = b.id AND p.active
WHERE b.approved AND NOT b.suspended AND NOT b.owner_disabled
  AND b.paid_until > now() AND b.city = 'Cochabamba'
GROUP BY b.id ORDER BY b.name;

-- Ventas por restaurante
SELECT b.name, count(DISTINCT o.id) AS pedidos, sum(o.total_cents) / 100.0 AS bolivianos
FROM orders o JOIN businesses b ON b.id = o.business_id
GROUP BY b.name ORDER BY bolivianos DESC;

-- Platos más pedidos
SELECT l.name, sum(l.quantity) AS porciones
FROM order_lines l GROUP BY l.name ORDER BY porciones DESC LIMIT 10;

-- Comprobantes pendientes de revisión
SELECT b.name, p.reference, p.receipt, p.created_at
FROM payments p JOIN businesses b ON b.id = p.business_id
WHERE p.status = 'pending' ORDER BY p.created_at;

-- Qué hizo cada administrador
SELECT actor_name, action, detail, at FROM audit ORDER BY at DESC LIMIT 20;
```

## Abrirla desde pgAdmin o psql

```powershell
& "C:\Program Files\PostgreSQL\18\bin\psql.exe" -U postgres -h 127.0.0.1 -d caserit
```

En pgAdmin: *Servers → PostgreSQL 18 → Databases → caserit → Schemas → public*, y ahí aparecen **Tables (9)** y **Views**, con cuatro por restaurante.

## Volver al archivo JSON

Renombrar o borrar `server/data/db.properties` hace que el servidor use otra vez `server/data/market.json`. Es el modo que usan las pruebas automáticas y sirve para trabajar sin tener PostgreSQL encendido. Los datos no se copian solos de PostgreSQL al archivo: esa dirección de la migración no está implementada.
