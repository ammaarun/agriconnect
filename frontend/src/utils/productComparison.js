export const MAX_COMPARE_ITEMS = 4;
export const MIN_COMPARE_ITEMS = 2;

export function toggleCompareSelection(selectedList, product, maxItems = MAX_COMPARE_ITEMS) {
  const list = Array.isArray(selectedList) ? selectedList : [];
  if (!product || !product.id) {
    return { items: list, limitReached: false };
  }
  const targetId = String(product.id);
  const exists = list.some((item) => String(item.id) === targetId);
  if (exists) {
    return {
      items: list.filter((item) => String(item.id) !== targetId),
      limitReached: false,
    };
  }
  if (list.length >= maxItems) {
    return {
      items: list,
      limitReached: true,
    };
  }
  return {
    items: [
      ...list,
      {
        id: product.id,
        name: product.name,
        price: product.price,
        unit: product.unit,
      },
    ],
    limitReached: false,
  };
}

export function canCompareProducts(selectedList) {
  return Array.isArray(selectedList)
    && selectedList.length >= MIN_COMPARE_ITEMS
    && selectedList.length <= MAX_COMPARE_ITEMS;
}
