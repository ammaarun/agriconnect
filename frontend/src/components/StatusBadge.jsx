export default function StatusBadge({ status }) {
  const normalized = String(status || '').toUpperCase();
  let variant = 'badge-neutral';

  if (
    ['APPROVED', 'DELIVERED', 'PAID', 'SUCCESS', 'SUCCEEDED', 'IN_STOCK', 'VISIBLE', 'RESOLVED', 'ACTIVE', 'CONFIRMED'].includes(
      normalized
    )
  ) {
    variant = 'badge-green';
  } else if (
    ['PENDING', 'PLACED', 'PACKED', 'LOW_STOCK', 'INITIATED', 'OPEN', 'PARTIALLY_SHIPPED', 'SHIPPED'].includes(
      normalized
    )
  ) {
    variant = 'badge-orange';
  } else if (['REJECTED', 'CANCELLED', 'FAILED', 'OUT_OF_STOCK', 'HIDDEN', 'BLOCKED', 'DISMISSED'].includes(normalized)) {
    variant = 'badge-red';
  } else if (['REFUNDED', 'PARTIALLY_REFUNDED', 'UNDER_REVIEW'].includes(normalized)) {
    variant = 'badge-blue';
  }

  return <span className={`badge ${variant}`}>{normalized.replaceAll('_', ' ') || 'UNKNOWN'}</span>;
}
