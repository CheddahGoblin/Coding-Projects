// Online ordering: checking the checkout form and saving the order.
// Every database function takes the pool as a parameter, so tests can pass in an in-memory database.

const MAX_QUANTITY = 99;
const MAX_ADDRESS_LENGTH = 200;   // same limits as the JavaFX delivery form
const MAX_NOTES_LENGTH = 1000;
const MIN_PHONE_DIGITS = 7;
const MAX_PHONE_DIGITS = 15;
const EARLIEST_TIME = '06:00';    // same delivery window the JavaFX time picker offers
const LATEST_TIME = '18:00';

// Today's date as YYYY-MM-DD in the server's local time zone.
const todayLocal = () => {
  const d = new Date();
  const pad = (n) => String(n).padStart(2, '0');
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`;
};

// True when s is a real calendar date written as YYYY-MM-DD.
const isValidDate = (s) => {
  if (!/^\d{4}-\d{2}-\d{2}$/.test(s)) return false;
  const [y, m, d] = s.split('-').map(Number);
  const date = new Date(Date.UTC(y, m - 1, d));
  return date.getUTCFullYear() === y && date.getUTCMonth() === m - 1 && date.getUTCDate() === d;
};

const formatMoney = (n) => `$${n.toFixed(2)}`;

// Checks the checkout form against the products currently for sale.
// Prices always come from the database, never from the browser.
// Returns { value: { lines, total, address, phone, deliveryDate, deliveryTime, notes } }
// or { error: '<message to show the customer>' }.
const validateOrder = (body, products, today = todayLocal()) => {
  if (!body || typeof body !== 'object') return { error: 'No order information was sent.' };

  const byId = new Map(products.map((p) => [String(p.id), p]));
  const items = Array.isArray(body.items) ? body.items : [];
  const seen = new Set();
  const lines = [];

  for (const item of items) {
    const product = item && byId.get(String(item.productId));
    if (!product) return { error: 'One of the selected materials is no longer available.' };
    if (seen.has(product.id)) return { error: 'Each material can only be listed once.' };
    seen.add(product.id);

    const quantity = Number(item.quantity);
    if (!Number.isInteger(quantity) || quantity < 0 || quantity > MAX_QUANTITY) {
      return { error: `Quantities must be whole numbers from 0 to ${MAX_QUANTITY}.` };
    }
    if (quantity > 0) {
      lines.push({ productId: product.id, name: product.name, unitPrice: Number(product.unit_price), quantity });
    }
  }
  if (lines.length === 0) return { error: 'Select at least one material.' };

  const address = String(body.address || '').trim();
  if (!address) return { error: 'A delivery address is required.' };
  if (address.length > MAX_ADDRESS_LENGTH) {
    return { error: `The address must be ${MAX_ADDRESS_LENGTH} characters or fewer.` };
  }

  const phone = String(body.phone || '').trim();
  if (phone) { // phone is optional
    const digits = phone.replace(/\D/g, '').length;
    if (!/^[0-9 +()\-.]+$/.test(phone) || digits < MIN_PHONE_DIGITS || digits > MAX_PHONE_DIGITS) {
      return { error: `Enter a phone number with ${MIN_PHONE_DIGITS} to ${MAX_PHONE_DIGITS} digits, or leave it blank.` };
    }
  }

  const deliveryDate = String(body.deliveryDate || '');
  if (!isValidDate(deliveryDate) || deliveryDate < today) {
    return { error: 'Choose a delivery date of today or later.' };
  }

  const deliveryTime = String(body.deliveryTime || '');
  if (!/^\d{2}:\d{2}$/.test(deliveryTime) || deliveryTime < EARLIEST_TIME || deliveryTime > LATEST_TIME) {
    return { error: 'Choose a delivery time between 6:00 AM and 6:00 PM.' };
  }

  const notes = String(body.notes || '').trim();
  if (notes.length > MAX_NOTES_LENGTH) {
    return { error: `Notes must be ${MAX_NOTES_LENGTH} characters or fewer.` };
  }

  // Work in cents so totals like 3 x 38.50 don't pick up floating-point errors
  const totalCents = lines.reduce((sum, l) => sum + Math.round(l.unitPrice * 100) * l.quantity, 0);

  return {
    value: { lines, total: totalCents / 100, address, phone, deliveryDate, deliveryTime, notes },
  };
};

// Products shown on the order page.
const listProducts = async (pool) => {
  const { rows } = await pool.query(
    'SELECT id, name, unit_price FROM products WHERE active ORDER BY name'
  );
  return rows;
};

// Saves the order, its line items, and the matching delivery for the JavaFX app,
// all in one transaction. Returns { orderId, deliveryId, total }.
// Card details are never sent here: this is a demo, so payment is recorded as "Credit Card" and paid.
const placeOrder = async (pool, user, order) => {
  const client = await pool.connect();
  try {
    await client.query('BEGIN');

    const { rows: [saved] } = await client.query(
      'INSERT INTO orders (user_id, total) VALUES ($1, $2) RETURNING id',
      [user.id, order.total]
    );

    for (const [i, line] of order.lines.entries()) {
      await client.query(
        `INSERT INTO order_items (order_id, line_no, product_id, quantity, unit_price)
         VALUES ($1, $2, $3, $4, $5)`,
        [saved.id, i + 1, line.productId, line.quantity, line.unitPrice]
      );
    }

    const notes = [`Web order #${saved.id}, ${formatMoney(order.total)} paid by card.`, order.notes]
      .filter(Boolean).join(' ');
    const { rows: [delivery] } = await client.query(
      `INSERT INTO deliveries (order_id, delivery_date, delivery_time, customer_name, address,
                               phone, payment_type, notes, delivered, paid)
       VALUES ($1, $2, $3, $4, $5, $6, 'Credit Card', $7, FALSE, TRUE)
       RETURNING id`,
      [saved.id, order.deliveryDate, order.deliveryTime, user.fullName, order.address, order.phone, notes]
    );

    // Same "amount @ price" format the JavaFX app uses, e.g. "3" @ "$45.00"
    for (const [i, line] of order.lines.entries()) {
      await client.query(
        `INSERT INTO delivery_items (delivery_id, sort_order, material, amount, price)
         VALUES ($1, $2, $3, $4, $5)`,
        [delivery.id, i, line.name, String(line.quantity), formatMoney(line.unitPrice)]
      );
    }

    await client.query('COMMIT');
    return { orderId: saved.id, deliveryId: delivery.id, total: order.total };
  } catch (error) {
    await client.query('ROLLBACK');
    throw error;
  } finally {
    client.release();
  }
};

module.exports = { MAX_QUANTITY, todayLocal, isValidDate, validateOrder, listProducts, placeOrder };
