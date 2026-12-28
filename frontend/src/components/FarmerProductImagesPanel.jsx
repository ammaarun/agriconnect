import { useRef } from 'react';
import { resolveImageUrl } from '../api/client.js';
import { getImageActionState } from '../utils/farmerProductImages.js';

export default function FarmerProductImagesPanel({
  productId,
  images,
  isPrimaryImage,
  onPrimaryToggle,
  onFileChange,
  onUpload,
  onReplace,
  onSetPrimary,
  onDelete,
  onClose,
  updatingImageId = null,
  updatingImageAction = null,
}) {
  const replaceInputRef = useRef(null);
  const replaceTargetIdRef = useRef(null);

  if (!productId) {
    return null;
  }

  const handleOpenReplacePicker = (imageId) => {
    if (updatingImageId || !replaceInputRef.current) {
      return;
    }
    replaceTargetIdRef.current = imageId;
    replaceInputRef.current.click();
  };

  const handleReplaceInputChange = (e) => {
    const file = e.target.files?.[0] || null;
    const targetImageId = replaceTargetIdRef.current;
    e.target.value = '';
    replaceTargetIdRef.current = null;
    if (file && targetImageId && onReplace) {
      onReplace(productId, targetImageId, file);
    }
  };

  return (
    <section className="card">
      <div className="card-header">
        <h2 style={{ margin: 0 }}>Product Images</h2>
        <button type="button" className="btn btn-ghost btn-sm" onClick={onClose}>
          Close
        </button>
      </div>
      <input
        ref={replaceInputRef}
        type="file"
        accept="image/png,image/jpeg,image/webp"
        aria-label="Select replacement product image"
        disabled={Boolean(updatingImageId)}
        onChange={handleReplaceInputChange}
        style={{ display: 'none' }}
      />
      <form
        onSubmit={onUpload}
        style={{
          display: 'flex',
          gap: '0.75rem',
          flexWrap: 'wrap',
          alignItems: 'center',
          marginBottom: '1rem',
        }}
      >
        <input
          type="file"
          accept="image/png,image/jpeg,image/webp"
          onChange={(e) => onFileChange(e.target.files?.[0] || null)}
          required
        />
        <label style={{ fontSize: '0.88rem', fontWeight: 600 }}>
          <input
            type="checkbox"
            checked={isPrimaryImage}
            onChange={(e) => onPrimaryToggle(e.target.checked)}
          />{' '}
          Set as primary image
        </label>
        <button type="submit" className="btn btn-primary btn-sm">
          Upload Image
        </button>
      </form>
      <div style={{ display: 'flex', gap: '1rem', flexWrap: 'wrap' }}>
        {images.map((img) => {
          const actionState = getImageActionState(img, updatingImageId, updatingImageAction);
          return (
            <div key={img.id} className="card" style={{ padding: '0.5rem', width: '220px' }}>
              <img
                src={resolveImageUrl(img.imageUrl)}
                alt="Product"
                style={{ width: '100%', height: '100px', objectFit: 'cover', borderRadius: '4px' }}
              />
              <div
                style={{
                  display: 'flex',
                  justifyContent: 'space-between',
                  alignItems: 'center',
                  gap: '0.35rem',
                  flexWrap: 'wrap',
                  marginTop: '0.5rem',
                }}
              >
                {actionState.showPrimaryBadge ? (
                  <span className="badge badge-green">Primary</span>
                ) : (
                  <button
                    type="button"
                    className="btn btn-outline btn-sm"
                    disabled={actionState.disabled}
                    onClick={() => onSetPrimary(productId, img.id)}
                  >
                    {actionState.setPrimaryLabel}
                  </button>
                )}
                <button
                  type="button"
                  className="btn btn-outline btn-sm"
                  disabled={actionState.disabled || Boolean(updatingImageId)}
                  onClick={() => handleOpenReplacePicker(img.id)}
                >
                  {actionState.replaceLabel}
                </button>
                <button
                  type="button"
                  className="btn btn-ghost btn-sm"
                  disabled={actionState.disabled}
                  onClick={() => onDelete(productId, img.id)}
                >
                  {actionState.deleteLabel}
                </button>
              </div>
            </div>
          );
        })}
      </div>
    </section>
  );
}
