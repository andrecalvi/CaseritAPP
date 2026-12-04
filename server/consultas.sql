-- server/consultas.sql
-- Consultas de ejemplo para la base caserit. Pegar en pgAdmin (Query Tool) o ejecutar con psql -f.

-- 1. Todos los usuarios
SELECT name AS nombre,
       email AS correo,
       CASE role WHEN 'admin' THEN 'Administrador' WHEN 'owner' THEN 'Dueno' ELSE 'Cliente' END AS rol,
       CASE WHEN disabled THEN 'Desactivada' ELSE 'Activa' END AS cuenta
FROM users
ORDER BY role, name;

-- 2. Cuantos usuarios hay de cada tipo
SELECT role AS rol, count(*) AS cantidad
FROM users
GROUP BY role
ORDER BY cantidad DESC;

-- 3. Clientes con sus pedidos y cuanto gastaron
SELECT u.name AS cliente,
       u.email AS correo,
       count(o.id) AS pedidos,
       coalesce(sum(o.total_cents), 0) / 100.0 AS bolivianos
FROM users u
LEFT JOIN orders o ON o.customer_id = u.id
WHERE u.role = 'client'
GROUP BY u.id, u.name, u.email
ORDER BY bolivianos DESC;

-- 4. Duenos con sus restaurantes
SELECT u.name AS dueno,
       u.email AS correo,
       b.name AS restaurante,
       CASE
           WHEN b.suspended THEN 'Suspendido'
           WHEN NOT b.approved THEN 'Pendiente de aprobacion'
           WHEN b.paid_until IS NULL OR b.paid_until <= now() THEN 'Afiliacion vencida'
           ELSE 'Publicado'
       END AS estado,
       b.paid_until AS vigencia
FROM users u
JOIN businesses b ON b.owner_id = u.id
WHERE u.role = 'owner'
ORDER BY u.name, b.name;

-- 5. Todos los pedidos con su cliente y su restaurante
SELECT b.name AS restaurante,
       u.name AS cliente,
       u.email AS correo,
       coalesce(o.status, 'por aceptar') AS estado,
       o.total_cents / 100.0 AS total,
       o.driver_name AS repartidor,
       o.created_at AS fecha
FROM orders o
JOIN users u ON u.id = o.customer_id
JOIN businesses b ON b.id = o.business_id
ORDER BY o.created_at DESC;

-- 6. Detalle de un pedido: que platos lleva
SELECT b.name AS restaurante,
       u.name AS cliente,
       l.name AS plato,
       l.quantity AS cantidad,
       l.unit_price_cents / 100.0 AS precio_unitario,
       (l.quantity * l.unit_price_cents) / 100.0 AS subtotal
FROM order_lines l
JOIN orders o ON o.id = l.order_id
JOIN users u ON u.id = o.customer_id
JOIN businesses b ON b.id = o.business_id
ORDER BY o.created_at DESC, l.ord;

-- 7. Resumen de ventas por restaurante
SELECT b.name AS restaurante,
       count(o.id) AS pedidos,
       sum(o.total_cents) / 100.0 AS bolivianos,
       round(avg(o.total_cents) / 100.0, 2) AS ticket_promedio
FROM businesses b
JOIN orders o ON o.business_id = b.id
GROUP BY b.name
ORDER BY bolivianos DESC;

-- 8. Platos mas pedidos
SELECT l.name AS plato,
       sum(l.quantity) AS porciones,
       sum(l.quantity * l.unit_price_cents) / 100.0 AS bolivianos
FROM order_lines l
GROUP BY l.name
ORDER BY porciones DESC;

-- 9. Comprobantes de afiliacion y su revision
SELECT b.name AS restaurante,
       p.reference AS referencia,
       p.receipt AS comprobante,
       p.amount_cents / 100.0 AS monto,
       p.status AS estado,
       p.reviewer_name AS reviso,
       p.note AS observacion,
       p.created_at AS enviado
FROM payments p
JOIN businesses b ON b.id = p.business_id
ORDER BY p.created_at DESC;

-- 10. Menu de cada restaurante
SELECT b.name AS restaurante,
       p.category AS categoria,
       p.name AS plato,
       p.price_cents / 100.0 AS precio,
       p.stock AS porciones,
       CASE WHEN p.active THEN 'Visible' ELSE 'Oculto' END AS estado
FROM products p
JOIN businesses b ON b.id = p.business_id
ORDER BY b.name, p.category, p.name;

-- 11. Historial de acciones del administrador
SELECT actor_name AS quien,
       action AS accion,
       detail AS detalle,
       at AS cuando
FROM audit
ORDER BY at DESC
LIMIT 30;

-- 12. Avisos enviados a cada usuario
SELECT u.name AS usuario,
       n.message AS aviso,
       CASE WHEN n.is_read THEN 'Leido' ELSE 'Sin leer' END AS estado,
       n.at AS cuando
FROM notifications n
JOIN users u ON u.id = n.user_id
ORDER BY n.at DESC;

-- 13. Seguimiento de estados de un pedido
SELECT b.name AS restaurante,
       u.name AS cliente,
       t.status AS estado,
       t.at AS cuando
FROM order_timeline t
JOIN orders o ON o.id = t.order_id
JOIN users u ON u.id = o.customer_id
JOIN businesses b ON b.id = o.business_id
ORDER BY o.created_at DESC, t.ord;

-- 14. Catalogo tal como lo ve un cliente
SELECT b.name AS restaurante,
       b.zone AS zona,
       b.shipping_cents / 100.0 AS envio,
       count(p.id) FILTER (WHERE p.active) AS platos_visibles
FROM businesses b
LEFT JOIN products p ON p.business_id = b.id
WHERE b.approved AND NOT b.suspended AND NOT b.owner_disabled
  AND b.paid_until > now() AND b.city = 'Cochabamba'
GROUP BY b.id, b.name, b.zone, b.shipping_cents
ORDER BY b.name;

-- 15. Pedidos pagados por QR y su comprobante
SELECT b.name AS restaurante,
       u.name AS cliente,
       o.total_cents / 100.0 AS total,
       coalesce(o.status, 'por aceptar') AS estado,
       o.payment_receipt AS comprobante,
       o.review_note AS motivo_del_rechazo
FROM orders o
JOIN users u ON u.id = o.customer_id
JOIN businesses b ON b.id = o.business_id
WHERE o.payment_method = 'qr'
ORDER BY o.created_at DESC;

-- 16. Restaurantes que aceptan pago por QR
SELECT name AS restaurante,
       CASE WHEN qr = '' THEN 'Solo efectivo' ELSE 'Efectivo y QR' END AS formas_de_pago,
       qr AS imagen_del_qr
FROM businesses
ORDER BY name;

-- 17. Vistas creadas para cada restaurante
SELECT table_name AS vista
FROM information_schema.views
WHERE table_schema = 'public' AND table_name LIKE 'v\_%'
ORDER BY table_name;
