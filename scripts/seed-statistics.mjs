// Run once against local Docker databases: node scripts/seed-statistics.mjs
// Re-running preserves existing seed orders. No payment services are contacted.
import { execFileSync } from 'node:child_process'

function sql(service, statement) {
  return execFileSync('docker', ['exec', '-i', `threet-coffee-${service}-db-1`, 'sh', '-c',
    'MYSQL_PWD=$MYSQL_PASSWORD mysql --default-character-set=utf8mb4 -u$MYSQL_USER $MYSQL_DATABASE --batch --skip-column-names'],
  { input: statement, encoding: 'utf8' }).trim()
}
const literal = value => value == null ? 'NULL' : `CONVERT(X'${Buffer.from(String(value), 'utf8').toString('hex')}' USING utf8mb4)`
const products = sql('catalog', `SELECT JSON_OBJECT('id',p.id,'name',p.name,'price',p.price,
  'image',p.image_url,'category',c.name) FROM products p JOIN categories c ON c.id=p.category_id
  WHERE p.available=1 ORDER BY p.id LIMIT 5;`).split('\n').filter(Boolean).map(line => JSON.parse(line))
const customer = sql('identity', "SELECT id FROM users WHERE role='CUSTOMER' ORDER BY id LIMIT 1;")
if (!products.length || !/^\d+$/.test(customer)) throw new Error('An existing product and customer account are required.')
const statements = ['START TRANSACTION;', 'SET @seed_today = DATE(UTC_TIMESTAMP() + INTERVAL 7 HOUR);']
for (let day = 0; day < 60; day++) {
  for (let index = 0; index < 2; index++) {
    const number = day * 2 + index
    const code = `SEED-STATS-${String(number + 1).padStart(3, '0')}`
    const product = products[(day + index) % products.length]
    const quantity = 1 + (day * 3 + index) % 4
    const subtotal = product.price * quantity
    const status = number % 13 === 0 ? 'CANCELLED' : 'COMPLETED'
    const payment = status === 'CANCELLED' ? 'UNPAID' : 'PAID'
    const created = `(@seed_today - INTERVAL ${day} DAY + INTERVAL ${3 + index * 5} HOUR)`
    statements.push(`
      INSERT INTO orders (order_code,user_id,customer_name,customer_phone,shipping_address,
        notes,payment_method,payment_status,status,subtotal,shipping_fee,total_amount,created_at,updated_at)
      SELECT '${code}',${customer},${literal('Khách hàng thống kê')},'0900000000',
        ${literal('Nhận tại cửa hàng 3T Coffee')},${literal('Dữ liệu khởi tạo thống kê - SEED-STATS')},
        'COD','${payment}','${status}',${subtotal},15000,${subtotal + 15000},${created},${created}
      WHERE NOT EXISTS (SELECT 1 FROM orders WHERE order_code='${code}');
      INSERT INTO order_items (order_id,product_id,product_name,product_image,category_name,unit_price,quantity,subtotal)
      SELECT o.id,${product.id},${literal(product.name)},${literal(product.image)},
        ${literal(product.category)},${product.price},${quantity},${subtotal}
      FROM orders o WHERE o.order_code='${code}'
        AND NOT EXISTS (SELECT 1 FROM order_items i WHERE i.order_id=o.id);
    `)
  }
}
statements.push('COMMIT;', `
  SELECT COUNT(*) AS seeded_orders, SUM(status='COMPLETED') AS completed_orders,
    SUM(status='CANCELLED') AS cancelled_orders,
    SUM(CASE WHEN payment_status='PAID' AND status<>'CANCELLED' THEN total_amount ELSE 0 END) AS revenue
  FROM orders WHERE order_code LIKE 'SEED-STATS-%';
  SELECT COUNT(*) AS seeded_items FROM order_items i JOIN orders o ON o.id=i.order_id
    WHERE o.order_code LIKE 'SEED-STATS-%';
`)
console.log('orders / completed / cancelled / revenue (VND), then item count:')
console.log(sql('order', statements.join('\n')))
