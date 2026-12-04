# Diagramas de Caserit

Diagramas generados a partir del código real del proyecto. Para verlos: en Android Studio, clic derecho sobre este archivo → *Open In → Preview*; en GitHub se dibujan solos; o copia cualquier bloque `mermaid` en [mermaid.live](https://mermaid.live) para exportarlo como imagen.

## 0. Diagrama de clases del núcleo (imagen lista para el informe)

![Diagrama de clases del núcleo](diagrama-de-clases.png)

Es el diagrama que conviene presentar: muestra la decisión de diseño principal del proyecto. `Market` guarda las reglas del negocio y depende solo de la interfaz `MarketPersistence`; las tres implementaciones (archivo del celular, archivo JSON y PostgreSQL) son intercambiables, y por eso se pudo pasar de JSON a PostgreSQL sin tocar una sola regla.

Notación usada, que es la estándar de UML:

| Símbolo | Significado |
|---|---|
| Caja con tres franjas | nombre de la clase arriba, atributos en medio, métodos abajo |
| `-` / `+` | atributo o método privado / público |
| `«interface»` | contrato: declara métodos pero no los implementa |
| Línea discontinua con triángulo hueco | la clase **implementa** esa interfaz |
| Línea con rombo relleno | **contiene**: el rombo va del lado de quien contiene |
| Línea con punta de flecha simple | **usa / depende de** |

Para regenerar la imagen si cambias algo:

```powershell
& "C:\Program Files\Android\Android Studio\jbr\bin\javac.exe" -encoding UTF-8 -d herramientas\clases herramientas\Diagrama.java
& "C:\Program Files\Android\Android Studio\jbr\bin\java.exe" -cp herramientas\clases Diagrama diagrama-de-clases.png
```

Los diagramas siguientes están en Mermaid y cubren el resto del sistema.

## 1. Vista general por capas

```mermaid
flowchart TB
    subgraph app["Módulo app · Android"]
        UI["Pantallas<br/>MainActivity · OwnerUi · AdministrationUi"]
        CM["ConnectedMarket<br/>elige API o datos locales"]
        FOTOS["DishPhotos"]
        MAPA["MapActivity · OsmMapView · OsmTiles"]
    end
    subgraph compartido["Dominio compartido"]
        MARKET["Market<br/>reglas, permisos y validación"]
        PERS["MarketPersistence<br/>interfaz"]
    end
    subgraph server["Módulo server · laptop"]
        API["ApiServer<br/>rutas HTTP y sesiones"]
        PG["PostgresPersistence"]
        DISK["Disk<br/>archivo JSON"]
    end
    BD[("PostgreSQL<br/>base caserit")]
    IMG[("server/data/images<br/>archivos JPEG")]

    UI --> CM
    UI --> FOTOS
    UI --> MAPA
    CM -->|HTTP| API
    CM --> MARKET
    API --> MARKET
    MARKET --> PERS
    PG -.implementa.-> PERS
    DISK -.implementa.-> PERS
    PG --> BD
    API --> IMG
    FOTOS -->|descarga| IMG
```

El mismo archivo `Market.kt` se compila en los dos módulos: la app lo usa para el modo local y el servidor para validar todo lo que llega por HTTP. Por eso una regla de negocio nunca puede saltarse desde el celular.

## 2. Dominio y persistencia

```mermaid
classDiagram
    class MarketPersistence {
        <<interface>>
        +read() String?
        +write(value String)
    }
    class Market {
        -persistence MarketPersistence
        -now() Instant
        -state JSONObject
        +load() JSONObject
        +login(id String?) JSONObject
        +register(name, email, role) JSONObject
        +registerAccount(name, email, role, credential) String
        +bootstrapAdmin(name, email, credential) String
        +adminSaveAccount(actorId, args, credential) JSONObject
        +action(command, args) JSONObject
        +sessionAction(userId, command, args) JSONObject
        +sessionView(userId String?) JSONObject
        +account(email String) JSONObject?
        +sessionIdentity(userId String) JSONObject?
        +published(business) Boolean
        -execute(state, user, command, args)
        -placeOrder(state, user, args)
        -change(mutation) JSONObject
        -view(state) JSONObject
        -seed() JSONObject
    }
    class PhonePersistence {
        -file AtomicFile
        +read() String?
        +write(value String)
    }
    class Disk {
        -file Path
        +read() String
        +write(value String)
    }
    class PostgresPersistence {
        -settings DatabaseSettings
        -legacy Path?
        -link Connection
        -publishedViews String
        +read() String
        +write(value String)
        +close()
        -createDatabase()
        -createSchema(connection)
        -readState(connection) JSONObject
        -writeState(connection, state)
        -viewPlan(state) Map
        -syncViews(connection, state)
    }
    class DatabaseSettings {
        +url String
        +user String
        +password String
        +label String
        +load(directory) DatabaseSettings$
    }

    Market o-- MarketPersistence : usa
    MarketPersistence <|.. PhonePersistence
    MarketPersistence <|.. Disk
    MarketPersistence <|.. PostgresPersistence
    PostgresPersistence --> DatabaseSettings
    PostgresPersistence ..> Table : construye el esquema
```

`Market` es el corazón: no conoce Android ni HTTP ni SQL, solo recibe un `MarketPersistence`. Eso permitió cambiar de archivo JSON a PostgreSQL sin tocar una sola regla de negocio.

## 3. Servidor

```mermaid
classDiagram
    class ApiServer {
        -storage MarketPersistence
        -market Market
        -images Path
        -sessions ConcurrentHashMap
        -attempts ConcurrentHashMap
        -http HttpServer
        +port Int
        +start()
        +close()
        -handle(exchange)
        -actor(exchange, required) String?
        -loginResult(id, authVersion) JSONObject
        -authLimit(exchange)
        -verifyStoredImage(command, args)
        -respond(exchange, code, value)
    }
    class Session {
        <<data>>
        +userId String
        +expires Instant
        +authVersion Long
    }
    class ApiError {
        +code Int
        +message String
    }
    class Passwords {
        <<object>>
        +hash(password) String
        +matches(password, hash) Boolean
        -derive(password, salt) ByteArray
    }
    class Table {
        <<internal>>
        +name String
        +columns List~Column~
        +children List~Child~
    }
    class Column {
        <<internal>>
        +name String
        +ddl String
        +write(row) Any?
        +read(result, row) Unit
    }
    class Child {
        <<internal>>
        +name String
        +field String
        +parentColumn String
        +columns List~Column~
    }

    ApiServer *-- Session
    ApiServer *-- ApiError
    ApiServer --> Market
    ApiServer ..> Passwords
    Table *-- Column
    Table *-- Child
    Child *-- Column
```

Las contraseñas solo pasan por `Passwords`: se derivan con PBKDF2-SHA256 y sal individual, y el hash nunca sale por la API.

## 4. Aplicación Android

```mermaid
classDiagram
    class CaseritApplication {
        +worker ExecutorService
        +market ConnectedMarket
        +photos DishPhotos
    }
    class ConnectedMarket {
        -prefs SharedPreferences
        -local Market
        +url String
        +remote Boolean
        +connected Boolean
        +load() JSONObject
        +configure(raw) JSONObject
        +login(id String?) JSONObject
        +signIn(email, password) JSONObject
        +register(name, email, role, password) JSONObject
        +action(command, args) JSONObject
        +adminSaveAccount(args, password) JSONObject
        +upload(bytes) String
        +published(business) Boolean
        -autoConnect()
        -connect(raw) JSONObject
        -request(path, body, base, auth, binary, timeout) JSONObject
    }
    class DishPhotos {
        -cache LruCache
        +prepare(uri) ByteArray
        +saveLocal(bytes) String
        +show(view, reference, base)
    }
    class NativeUi {
        <<open>>
        +dp(value) Int
        +canInteract() Boolean
        +root() LinearLayout
        +scroll(parent) LinearLayout
        +dialogForm() LinearLayout
        +dialog(title, content, confirm, ...) AlertDialog
        +options(title, values, onPick)
        +confirm(message, confirm, action)
        +openLink(uri)
        +toast(message)
        +showError(message)
    }
    class EditorHost {
        <<interface>>
        +ui NativeUi
        +state JSONObject
        +user JSONObject?
        +editorDraft JSONObject
        +isPublished(business) Boolean
        +navigate(target)
        +submit(command, args, done)
        +openEditor(draft, target)
        +draftField(parent, key, title, numeric) EditText
        +draftCheck(parent, key, title)
        +captureDraft()
        +pickPhoto(key)
        +showPhoto(parent, reference, description, height)
        +showThumb(parent, reference, description, size)
        +pickBusinessLocation()
        +reload()
    }
    class MainActivity {
        -state JSONObject
        -page String
        -cart LinkedHashMap
        -editorDraft JSONObject
        -busy Boolean
        +render()
        +navigate(target)
        -explorePage(body)
        -businessPage(body)
        -cartPage(body)
        -ordersPage(body)
        -accountPage(body)
        -userEditor(body)
        -runOperation(work, done)
        -refreshRemote()
        -processPhoto(uri)
    }
    class OwnerUi {
        -host EditorHost
        +manage(body)
        +businessEditor(body)
        +productEditor(body)
        +membership(body)
        +paymentEditor(body)
    }
    class AdministrationUi {
        -ui NativeUi
        -state JSONObject
        +dashboard(body)
        +users(body, query, filter, onSearch, onFilter)
        +payments(body, filter, onFilter)
        +businesses(body)
        +audit(body)
        -reviewDialog(title, message, confirm, command, args)
    }
    class MapActivity {
        -map OsmMapView
    }
    class SessionExpiredException

    Activity <|-- NativeUi
    NativeUi <|-- MainActivity
    NativeUi <|-- MapActivity
    EditorHost <|.. MainActivity
    MainActivity *-- OwnerUi
    MainActivity ..> AdministrationUi
    OwnerUi --> EditorHost
    AdministrationUi --> NativeUi
    CaseritApplication *-- ConnectedMarket
    CaseritApplication *-- DishPhotos
    MainActivity --> CaseritApplication
    ConnectedMarket o-- Market : modo local
    ConnectedMarket ..> SessionExpiredException
    MapActivity *-- OsmMapView
```

`MainActivity` implementa `EditorHost`, así que `OwnerUi` depende de una interfaz y no de la Activity concreta: las pantallas del dueño se pueden mover o probar sin arrastrar toda la navegación.

No todo el estilo son clases: `UiComponents.kt` son funciones de extensión sobre `NativeUi` (`card`, `primaryButton`, `badge`, `chips`, `edit`, `metaLine`…), y `Palette` es un objeto con los colores. `UiIcon` sí es una clase: hereda de `Drawable` y dibuja cada icono con `Canvas`.

## 5. Mapa

```mermaid
classDiagram
    class OsmMapView {
        +markers List~MapMarker~
        +picking Boolean
        +selected GeoPoint?
        +center WorldPoint
        +zoom Double
        +centerOn(point)
        +changeZoom(delta)
        +retry()
    }
    class OsmTiles {
        +request(key, onReady)
        -cacheFile(key) File
    }
    class Mercator {
        <<object>>
        +toWorld(point) WorldPoint
        +toGeo(point) GeoPoint
    }
    class GeoPoint {
        <<data>>
        +lat Double
        +lng Double
    }
    class WorldPoint {
        <<data>>
        +x Double
        +y Double
    }
    class MapMarker {
        <<data>>
        +point GeoPoint
        +name String
    }
    class TileKey {
        <<data>>
        +x Int
        +y Int
        +zoom Int
    }

    OsmMapView --> OsmTiles
    OsmMapView ..> Mercator
    OsmMapView *-- MapMarker
    MapMarker *-- GeoPoint
    OsmTiles *-- TileKey
    Mercator ..> WorldPoint
    Mercator ..> GeoPoint
```

## 6. Modelo de datos · entidad-relación

Las entidades no son clases de Kotlin: viajan como JSON entre la app y el servidor, y se guardan como filas en PostgreSQL. Este es el modelo que está creado en la base `caserit` (detalle completo en [BASE-DE-DATOS.md](BASE-DE-DATOS.md)).

```mermaid
erDiagram
    USERS ||--o{ BUSINESSES : "es dueño de"
    USERS ||--o{ ORDERS : "hace"
    USERS ||--o{ NOTIFICATIONS : recibe
    USERS ||--o{ AUDIT : registra
    USERS |o--o{ PAYMENTS : revisa
    BUSINESSES ||--o{ PRODUCTS : ofrece
    BUSINESSES ||--o{ PAYMENTS : "paga afiliación"
    BUSINESSES ||--o{ ORDERS : recibe
    ORDERS ||--|{ ORDER_LINES : contiene
    ORDERS ||--o{ ORDER_TIMELINE : "cambia de estado"
    PRODUCTS ||--o{ ORDER_LINES : "se pide en"

    USERS {
        text id PK
        text name
        text email UK
        text role "client owner admin"
        text credential "hash PBKDF2"
        boolean disabled
        bigint auth_version
    }
    BUSINESSES {
        text id PK
        text owner_id FK
        text name
        text category
        text city "Cochabamba"
        double lat
        double lng
        bigint shipping_cents
        boolean is_open
        boolean approved
        boolean suspended
        timestamptz paid_until
        text image
        text qr "foto del QR de cobro"
    }
    PRODUCTS {
        text id PK
        text business_id FK
        text name
        text category
        bigint price_cents
        bigint stock
        boolean active
        text image
    }
    PAYMENTS {
        text id PK
        text business_id FK
        text reference
        text receipt "foto del comprobante"
        bigint amount_cents "9900"
        bigint days "30"
        text status "pending approved rejected"
        text note
        text reviewer_id FK
    }
    ORDERS {
        text id PK
        text customer_id FK
        text business_id FK
        text customer
        text address
        bigint total_cents
        text status "received onWay delivered rejected"
        text driver_name
        text payment_method "cash_on_delivery o qr"
        text payment_receipt "comprobante del pago por QR"
        text review_note "motivo del rechazo"
    }
    ORDER_LINES {
        text order_id PK "tambien FK a orders"
        integer ord PK
        text product_id FK
        text name
        bigint unit_price_cents
        bigint quantity
    }
    ORDER_TIMELINE {
        text order_id PK "tambien FK a orders"
        integer ord PK
        text status
        timestamptz at
    }
    AUDIT {
        text id PK
        text actor_id FK
        text action
        text resource
        text detail
        timestamptz at
    }
    NOTIFICATIONS {
        text id PK
        text user_id FK
        text message
        boolean is_read
    }
```

Además, por cada restaurante existen cuatro vistas (`v_<nombre>_info`, `_platos`, `_pedidos`, `_pagos`) que el servidor crea y borra solo.

## 7. Flujo de una afiliación

```mermaid
sequenceDiagram
    participant D as Dueño (app)
    participant S as ApiServer
    participant M as Market
    participant BD as PostgreSQL
    participant A as Administrador (app)

    D->>S: POST /api/images (foto del comprobante)
    S->>S: valida tamaño, reescribe el JPEG y quita metadatos
    S-->>D: /images/uuid.jpg
    D->>S: POST /api/action submitPayment
    S->>S: verifyStoredImage comprueba que la foto exista
    S->>M: sessionAction(dueño, submitPayment)
    M->>M: exige comprobante, referencia única y que no haya otro pago pendiente
    M->>BD: write en una transacción
    S-->>D: estado actualizado
    A->>S: GET /api/state
    S-->>A: pagos pendientes con la foto
    A->>S: POST /api/action reviewPayment (approve, nota)
    S->>M: sessionAction(admin, reviewPayment)
    M->>M: solo rol admin, nota obligatoria, no duplica días
    M->>BD: paid_until += 30 días
    M->>BD: notificación para el dueño
    S-->>A: pago aprobado
```
