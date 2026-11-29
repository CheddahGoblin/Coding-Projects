const express = require('express');
const session = require('express-session');
const http = require('http');
const path = require('path');
require('dotenv').config({ path: path.join(__dirname, '..', '.env') });
const { escapeHtml, validateRegistration } = require('./lib/validation');
const { authenticateUser, createCustomer, loginUser, requireAuth, requireAuthApi } = require('./lib/auth');
const { listProducts, placeOrder, validateOrder } = require('./lib/orders');

// Builds the Express app. The database pool is passed in so tests can supply
// an in-memory database instead of the live Supabase one.
const createApp = ({ pool, sessionSecret = process.env.SESSION_SECRET }) => {
  if (!sessionSecret) {
    throw new Error('SESSION_SECRET is missing from .env');
  }

  const app = express();

  // Middleware to parse form data and JSON payloads
  app.use(express.urlencoded({ extended: true }));
  app.use(express.json());

  app.get('/', (req, res) => {
    res.sendFile(path.join(__dirname, 'index.html'));
  });

  // Configure session management
  app.use(session({
    secret: sessionSecret,
    resave: false,
    saveUninitialized: false,
    cookie: {
      maxAge: 600000,      // 10 minutes
      httpOnly: true,
      sameSite: 'lax',
      // secure: true,     // turn on once the site is served over HTTPS
    },
  }));

  // POST Route: Process login submissions
  app.post('/login', async (req, res) => {
    const email = req.body.email || req.body.username;
    try {
      const user = await authenticateUser(pool, email, req.body.password);
      if (!user) {
        return res.redirect('/?error=login');
      }
      await loginUser(req, user);
      res.redirect('/order');
    } catch (error) {
      console.error('Login error:', error.message);
      res.redirect('/?error=server');
    }
  });

  // POST Route: Create a new customer account
  app.post('/register', async (req, res) => {
    const result = validateRegistration(req.body);
    if (result.error) {
      return res.redirect(`/?error=${result.error}&form=register`);
    }

    try {
      const user = await createCustomer(pool, result.value);
      await loginUser(req, user);
      res.redirect('/order');
    } catch (error) {
      if (error.code === '23505') { // unique violation: email already registered
        return res.redirect('/?error=exists&form=register');
      }
      console.error('Register error:', error.message);
      res.redirect('/?error=server&form=register');
    }
  });

  // GET Route: Protected Dashboard
  app.get('/dashboard', requireAuth, (req, res) => {
    res.send(`<h1>Welcome, ${escapeHtml(req.session.user.fullName)}!</h1><a href="/logout">Logout</a>`);
  });

  // GET Route: Order page (materials, checkout, delivery address)
  app.get('/order', requireAuth, (req, res) => {
    res.sendFile(path.join(__dirname, 'order.html'));
  });

  // GET Route: Materials the customer can order, from the products table
  app.get('/api/products', requireAuthApi, async (req, res) => {
    try {
      res.json(await listProducts(pool));
    } catch (error) {
      console.error('Products error:', error.message);
      res.status(500).json({ error: 'Could not load materials.' });
    }
  });

  // POST Route: Place an order. Prices and the total are worked out here from the database,
  // never taken from the browser. Saves the order and its delivery for the JavaFX app.
  app.post('/api/orders', requireAuthApi, async (req, res) => {
    try {
      const result = validateOrder(req.body, await listProducts(pool));
      if (result.error) {
        return res.status(400).json({ error: result.error });
      }
      const placed = await placeOrder(pool, req.session.user, result.value);
      res.status(201).json(placed);
    } catch (error) {
      console.error('Place order error:', error.message);
      res.status(500).json({ error: 'Your order could not be placed. Please try again.' });
    }
  });

  // GET Route: The logged-in customer's orders (query tied to the session user)
  app.get('/orders', requireAuth, async (req, res) => {
    try {
      const { rows } = await pool.query(
        'SELECT id, status, total, placed_at FROM orders WHERE user_id = $1 ORDER BY placed_at DESC',
        [req.session.user.id]
      );
      res.json(rows);
    } catch (error) {
      console.error('Orders error:', error.message);
      res.status(500).send('Could not load orders.');
    }
  });

  // GET Route: Process log outs
  app.get('/logout', (req, res) => {
    req.session.destroy(() => {
      res.redirect('/');
    });
  });

  return app;
};

module.exports = { createApp };

// Only connect to Supabase and listen when run directly (node app.js), not when imported by tests.
if (require.main === module) {
  const pool = require('./db');
  http.createServer(createApp({ pool })).listen(3000, () => console.log('Server running on http://localhost:3000'));
}
