import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const checkoutJsxPath = path.resolve(__dirname, '../src/pages/CheckoutPage.jsx');
const componentsCssPath = path.resolve(__dirname, '../src/styles/components.css');

test('CheckoutPage removes inline two-column grid override and preserves section order and payment flows', () => {
  const jsx = fs.readFileSync(checkoutJsxPath, 'utf8');

  assert.equal(jsx.includes("gridTemplateColumns: 'minmax(0, 1.4fr) minmax(280px, 1fr)'"), false);
  assert.ok(jsx.includes('className="checkout-layout"'));
  assert.ok(jsx.includes('className="checkout-payment-options"'));
  assert.ok(jsx.includes('className="btn btn-accent checkout-place-order-btn"'));

  const addrIdx = jsx.indexOf('1. Delivery Address');
  const payIdx = jsx.indexOf('2. Payment Method');
  const sumIdx = jsx.indexOf('<h2>Order Summary</h2>');
  assert.ok(addrIdx > -1 && payIdx > addrIdx && sumIdx > payIdx);

  assert.ok(jsx.includes("value=\"COD\""));
  assert.ok(jsx.includes("value=\"ONLINE\""));
  assert.ok(jsx.includes("'/consumer/checkout/preview'"));
  assert.ok(jsx.includes("'/consumer/orders'"));
  assert.ok(jsx.includes("'/consumer/payments/cod'"));
  assert.ok(jsx.includes("'/consumer/payments/razorpay/order'"));
});

test('components.css defines responsive checkout layout rules for mobile, tablet, and desktop', () => {
  const css = fs.readFileSync(componentsCssPath, 'utf8');

  assert.match(css, /\.checkout-layout\s*\{[\s\S]*grid-template-columns:\s*minmax\(0,\s*1\.4fr\)\s+minmax\(280px,\s*1fr\);/);
  assert.match(css, /@media\s*\(max-width:\s*959px\)\s*\{[\s\S]*\.checkout-layout\s*\{[\s\S]*grid-template-columns:\s*minmax\(0,\s*1fr\);/);
  assert.match(css, /@media\s*\(max-width:\s*767px\)\s*\{[\s\S]*\.checkout-payment-options\s*\{[\s\S]*flex-direction:\s*column;/);
  assert.match(css, /\.checkout-place-order-btn\s*\{[\s\S]*width:\s*100%;[\s\S]*min-block-size:\s*46px;/);
  assert.match(css, /\.checkout-address-details\s*\{[\s\S]*min-inline-size:\s*0;[\s\S]*overflow-wrap:\s*break-word;/);
});
