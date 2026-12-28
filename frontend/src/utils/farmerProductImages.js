import apiClient from '../api/client.js';

export const MAX_PRODUCT_IMAGE_BYTES = 5 * 1024 * 1024;
export const ALLOWED_PRODUCT_IMAGE_TYPES = ['image/jpeg', 'image/png', 'image/webp'];

export function validateProductImageFile(file) {
  if (!file) {
    return { valid: false, message: 'Please select an image file.' };
  }
  if (typeof file.size === 'number') {
    if (file.size <= 0) {
      return { valid: false, message: 'Image file must not be empty.' };
    }
    if (file.size > MAX_PRODUCT_IMAGE_BYTES) {
      return { valid: false, message: 'File size exceeds the 5 MB limit.' };
    }
  }
  if (file.type && !ALLOWED_PRODUCT_IMAGE_TYPES.includes(file.type.toLowerCase())) {
    return { valid: false, message: 'Only JPEG, PNG, and WebP images are allowed.' };
  }
  if (file.type === '' && file.name && !/\.(jpe?g|png|webp)$/i.test(file.name)) {
    return { valid: false, message: 'Only JPEG, PNG, and WebP images are allowed.' };
  }
  return { valid: true, message: '' };
}

export function getImageActionState(image, updatingImageId = null, updatingAction = null) {
  const isPrimary = Boolean(image?.primary);
  const isBusy = Boolean(updatingImageId && image?.id === updatingImageId);
  return {
    isPrimary,
    showPrimaryBadge: isPrimary,
    showSetPrimaryButton: !isPrimary,
    setPrimaryLabel: isBusy && updatingAction !== 'replace' && updatingAction !== 'delete'
      ? 'Updating...'
      : 'Set as Primary',
    replaceLabel: isBusy && updatingAction === 'replace' ? 'Replacing...' : 'Replace Image',
    deleteLabel: isBusy && updatingAction === 'delete' ? 'Deleting...' : 'Delete',
    disabled: isBusy,
  };
}

export async function fetchProductImages(productId, client = apiClient) {
  const { data } = await client.get(`/farmer/products/${productId}/images`);
  return data || [];
}

export async function uploadProductImage(productId, file, isPrimary, client = apiClient) {
  const formData = new FormData();
  formData.append('file', file);
  const { data } = await client.post(
    `/farmer/products/${productId}/images?primary=${Boolean(isPrimary)}`,
    formData,
    { headers: { 'Content-Type': 'multipart/form-data' } }
  );
  return data;
}

export async function replaceProductImage(productId, imageId, file, client = apiClient) {
  const formData = new FormData();
  formData.append('file', file);
  const { data } = await client.put(
    `/farmer/products/${productId}/images/${imageId}`,
    formData,
    { headers: { 'Content-Type': 'multipart/form-data' } }
  );
  return data;
}

export async function setPrimaryProductImage(productId, imageId, client = apiClient) {
  const { data } = await client.patch(`/farmer/products/${productId}/images/${imageId}/primary`);
  return data;
}

export async function deleteProductImage(productId, imageId, client = apiClient) {
  await client.delete(`/farmer/products/${productId}/images/${imageId}`);
}
