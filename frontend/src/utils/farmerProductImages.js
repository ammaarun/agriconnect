import apiClient from '../api/client.js';

export function getImageActionState(image, updatingImageId = null) {
  const isPrimary = Boolean(image?.primary);
  const isBusy = Boolean(updatingImageId && image?.id === updatingImageId);
  return {
    isPrimary,
    showPrimaryBadge: isPrimary,
    showSetPrimaryButton: !isPrimary,
    setPrimaryLabel: isBusy ? 'Updating...' : 'Set as Primary',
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

export async function setPrimaryProductImage(productId, imageId, client = apiClient) {
  const { data } = await client.patch(`/farmer/products/${productId}/images/${imageId}/primary`);
  return data;
}

export async function deleteProductImage(productId, imageId, client = apiClient) {
  await client.delete(`/farmer/products/${productId}/images/${imageId}`);
}
