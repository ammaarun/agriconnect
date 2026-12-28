import test from 'node:test';
import assert from 'node:assert/strict';
import { extractApiError, resolveImageUrl } from '../src/api/client.js';
import {
  deleteProductImage,
  fetchProductImages,
  getImageActionState,
  MAX_PRODUCT_IMAGE_BYTES,
  replaceProductImage,
  setPrimaryProductImage,
  uploadProductImage,
  validateProductImageFile,
} from '../src/utils/farmerProductImages.js';

test('getImageActionState shows Set as Primary only for non-primary images', () => {
  const primaryState = getImageActionState({ id: 'img-1', primary: true }, null);
  assert.equal(primaryState.showPrimaryBadge, true);
  assert.equal(primaryState.showSetPrimaryButton, false);
  assert.equal(primaryState.disabled, false);

  const secondaryState = getImageActionState({ id: 'img-2', primary: false }, null);
  assert.equal(secondaryState.showPrimaryBadge, false);
  assert.equal(secondaryState.showSetPrimaryButton, true);
  assert.equal(secondaryState.setPrimaryLabel, 'Set as Primary');
  assert.equal(secondaryState.disabled, false);

  const busyState = getImageActionState({ id: 'img-2', primary: false }, 'img-2');
  assert.equal(busyState.setPrimaryLabel, 'Updating...');
  assert.equal(busyState.disabled, true);
});

test('setPrimaryProductImage calls PATCH endpoint and returns updated primary metadata', async () => {
  const calls = [];
  const mockClient = {
    async patch(url) {
      calls.push(url);
      return {
        data: {
          id: 'img-2',
          productId: 'prod-1',
          imageUrl: 'https://res.cloudinary.com/demo/image/upload/v1/agriconnect/products/prod-1/abc.jpg',
          primary: true,
        },
      };
    },
  };

  const res = await setPrimaryProductImage('prod-1', 'img-2', mockClient);
  assert.deepEqual(calls, ['/farmer/products/prod-1/images/img-2/primary']);
  assert.equal(res.primary, true);
  assert.equal(
    resolveImageUrl(res.imageUrl, 'https://api.agriconnect.example/api'),
    'https://res.cloudinary.com/demo/image/upload/v1/agriconnect/products/prod-1/abc.jpg'
  );
});

test('setPrimaryProductImage propagates failure cleanly through extractApiError', async () => {
  const mockClient = {
    async patch() {
      const error = new Error('Request failed');
      error.response = { data: { message: 'Product image not found' } };
      throw error;
    },
  };

  await assert.rejects(
    async () => setPrimaryProductImage('prod-1', 'missing-id', mockClient),
    (err) => {
      const parsed = extractApiError(err, 'Could not update primary image.');
      assert.equal(parsed.message, 'Product image not found');
      return true;
    }
  );
});

test('fetchProductImages, uploadProductImage, and deleteProductImage preserve existing contracts', async () => {
  globalThis.FormData = globalThis.FormData || class {
    constructor() {
      this.entries = [];
    }
    append(k, v) {
      this.entries.push([k, v]);
    }
  };

  const ops = [];
  const mockClient = {
    async get(url) {
      ops.push(['GET', url]);
      return { data: [{ id: 'img-1', imageUrl: '/api/product-images/legacy.png', primary: true }] };
    },
    async post(url, body, config) {
      ops.push(['POST', url, body, config?.headers?.['Content-Type']]);
      return { data: { id: 'img-2', imageUrl: 'https://res.cloudinary.com/demo/image/upload/v1/new.png', primary: false } };
    },
    async delete(url) {
      ops.push(['DELETE', url]);
    },
  };

  const listed = await fetchProductImages('prod-1', mockClient);
  assert.equal(listed.length, 1);

  const uploaded = await uploadProductImage('prod-1', { name: 'tomato.png' }, false, mockClient);
  assert.equal(uploaded.id, 'img-2');

  await deleteProductImage('prod-1', 'img-1', mockClient);

  assert.equal(ops[0][0], 'GET');
  assert.equal(ops[0][1], '/farmer/products/prod-1/images');
  assert.equal(ops[1][0], 'POST');
  assert.equal(ops[1][1], '/farmer/products/prod-1/images?primary=false');
  assert.equal(ops[1][3], 'multipart/form-data');
  assert.deepEqual(ops[2], ['DELETE', '/farmer/products/prod-1/images/img-1']);
});

test('replaceProductImage sends PUT multipart request and preserves response metadata', async () => {
  globalThis.FormData = globalThis.FormData || class {
    constructor() {
      this.entries = [];
    }
    append(k, v) {
      this.entries.push([k, v]);
    }
  };

  const calls = [];
  const mockClient = {
    async put(url, body, config) {
      calls.push([url, body, config?.headers?.['Content-Type']]);
      return {
        data: {
          id: 'img-1',
          productId: 'prod-1',
          imageUrl: 'https://res.cloudinary.com/demo/image/upload/v2/replaced.png',
          primary: true,
          sortOrder: 0,
        },
      };
    },
  };

  const updated = await replaceProductImage('prod-1', 'img-1', { name: 'new.png' }, mockClient);
  assert.equal(updated.id, 'img-1');
  assert.equal(updated.primary, true);
  assert.equal(calls.length, 1);
  assert.equal(calls[0][0], '/farmer/products/prod-1/images/img-1');
  assert.equal(calls[0][2], 'multipart/form-data');
});

test('getImageActionState and validateProductImageFile handle replace busy state and validation errors', async () => {
  const replacingState = getImageActionState({ id: 'img-1', primary: true }, 'img-1', 'replace');
  assert.equal(replacingState.disabled, true);
  assert.equal(replacingState.replaceLabel, 'Replacing...');

  const idleState = getImageActionState({ id: 'img-1', primary: false }, null, null);
  assert.equal(idleState.disabled, false);
  assert.equal(idleState.replaceLabel, 'Replace Image');

  assert.equal(validateProductImageFile(null).valid, false);
  assert.equal(validateProductImageFile({ size: 0, type: 'image/png' }).valid, false);
  assert.equal(validateProductImageFile({ size: MAX_PRODUCT_IMAGE_BYTES + 1, type: 'image/png' }).valid, false);
  assert.equal(validateProductImageFile({ size: 1024, type: 'image/svg+xml' }).valid, false);
  assert.equal(validateProductImageFile({ size: 1024, type: 'image/webp', name: 'ok.webp' }).valid, true);

  const mockClient = {
    async put() {
      const error = new Error('Request failed');
      error.response = { data: { message: 'Image storage service is temporarily unavailable.' } };
      throw error;
    },
  };
  await assert.rejects(
    async () => replaceProductImage('prod-1', 'img-1', { name: 'bad.png' }, mockClient),
    (err) => {
      assert.equal(extractApiError(err, 'Fallback').message, 'Image storage service is temporarily unavailable.');
      return true;
    }
  );
});
