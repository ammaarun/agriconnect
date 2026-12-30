import { useCallback, useEffect, useState } from 'react';
import { useLocation } from 'react-router-dom';
import apiClient, { extractApiError, formatCurrency } from '../api/client';
import {
  analyzeProductListing,
  getFarmerInventoryInsights,
} from '../api/farmerIntelligence';
import FarmerInventoryAssistantSection from '../components/FarmerInventoryAssistantSection';
import FarmerListingAssistantPanel from '../components/FarmerListingAssistantPanel';
import FarmerProductImagesPanel from '../components/FarmerProductImagesPanel';
import FormField from '../components/FormField';
import StatusBadge from '../components/StatusBadge';
import {
  deleteProductImage,
  fetchProductImages,
  replaceProductImage,
  setPrimaryProductImage,
  uploadProductImage,
  validateProductImageFile,
} from '../utils/farmerProductImages';

const EMPTY_PRODUCT = {
  categoryId: '',
  name: '',
  description: '',
  price: '',
  unit: 'KG',
  availableQuantity: '0',
  harvestDate: '',
  expiryDate: '',
  farmingType: 'ORGANIC',
  location: '',
};

export default function FarmerProductsPage() {
  const location = useLocation();
  const [products, setProducts] = useState([]);
  const [categories, setCategories] = useState([]);
  const [form, setForm] = useState(EMPTY_PRODUCT);
  const [editingId, setEditingId] = useState(null);
  const [stockEdit, setStockEdit] = useState({
    productId: null,
    productName: '',
    type: 'RESTOCK',
    quantityChange: '',
    note: '',
    isEstimatedSuggestion: false,
  });
  const [inventoryWindowDays, setInventoryWindowDays] = useState(30);
  const [inventoryInsights, setInventoryInsights] = useState(null);
  const [inventoryLoading, setInventoryLoading] = useState(true);
  const [inventoryError, setInventoryError] = useState('');
  const [listingAnalysis, setListingAnalysis] = useState(null);
  const [listingLoading, setListingLoading] = useState(false);
  const [listingError, setListingError] = useState('');
  const [imagePanel, setImagePanel] = useState({ productId: null, images: [] });
  const [selectedFile, setSelectedFile] = useState(null);
  const [isPrimaryImage, setIsPrimaryImage] = useState(true);
  const [updatingImageId, setUpdatingImageId] = useState(null);
  const [updatingImageAction, setUpdatingImageAction] = useState(null);

  const [statusMsg, setStatusMsg] = useState('');
  const [errorMsg, setErrorMsg] = useState('');
  const [fieldErrors, setFieldErrors] = useState({});

  const loadData = useCallback(async () => {
    try {
      const [prodRes, catRes] = await Promise.all([
        apiClient.get('/farmer/products', { params: { page: 0, size: 50 } }),
        apiClient.get('/categories'),
      ]);
      setProducts(prodRes.data?.content || []);
      const cats = catRes.data || [];
      setCategories(cats);
      setForm((prev) => ({ ...prev, categoryId: prev.categoryId || cats[0]?.id || '' }));
    } catch (err) {
      setErrorMsg(extractApiError(err, 'Could not load products.').message);
    }
  }, []);

  const loadInventoryInsights = useCallback(async (days) => {
    setInventoryLoading(true);
    setInventoryError('');
    try {
      const data = await getFarmerInventoryInsights(days);
      setInventoryInsights(data);
    } catch (err) {
      setInventoryError(extractApiError(err, 'Could not load Smart Inventory Assistant.').message);
    } finally {
      setInventoryLoading(false);
    }
  }, []);

  useEffect(() => {
    loadData();
  }, [loadData]);

  useEffect(() => {
    loadInventoryInsights(inventoryWindowDays);
  }, [loadInventoryInsights, inventoryWindowDays]);

  useEffect(() => {
    const incomingDraft = location.state?.restockDraft;
    if (incomingDraft?.productId) {
      setStockEdit(incomingDraft);
      setStatusMsg(
        incomingDraft.isEstimatedSuggestion
          ? `Prepared suggested restock (+${incomingDraft.quantityChange}) for ${incomingDraft.productName}. Review and approve below before stock changes.`
          : `Opened stock adjustment for ${incomingDraft.productName}. Enter quantity and approve below.`
      );
    }
  }, [location.state]);

  const handleSaveProduct = async (e) => {
    e.preventDefault();
    setStatusMsg('');
    setErrorMsg('');
    setFieldErrors({});
    try {
      const basePayload = {
        categoryId: form.categoryId,
        name: form.name.trim(),
        description: form.description.trim(),
        price: Number(form.price),
        unit: form.unit,
        harvestDate: form.harvestDate || null,
        expiryDate: form.expiryDate || null,
        farmingType: form.farmingType,
        location: form.location.trim(),
      };

      if (editingId) {
        await apiClient.put(`/farmer/products/${editingId}`, basePayload);
        setStatusMsg('Product updated.');
      } else {
        await apiClient.post('/farmer/products', {
          ...basePayload,
          availableQuantity: Number(form.availableQuantity),
        });
        setStatusMsg('Product created with PENDING admin approval.');
      }

      setEditingId(null);
      setForm((prev) => ({ ...EMPTY_PRODUCT, categoryId: categories[0]?.id || prev.categoryId }));
      loadData();
      loadInventoryInsights(inventoryWindowDays);
    } catch (err) {
      const parsed = extractApiError(err, 'Could not save product.');
      setErrorMsg(parsed.message);
      setFieldErrors(parsed.fieldErrors);
    }
  };

  const startEdit = (product) => {
    setEditingId(product.id);
    setForm({
      categoryId: product.categoryId,
      name: product.name,
      description: product.description || '',
      price: String(product.price),
      unit: product.unit,
      availableQuantity: String(product.availableQuantity),
      harvestDate: product.harvestDate || '',
      expiryDate: product.expiryDate || '',
      farmingType: product.farmingType || 'ORGANIC',
      location: product.location || '',
    });
  };

  const handleSoftDelete = async (productId) => {
    setErrorMsg('');
    setStatusMsg('');
    try {
      await apiClient.delete(`/farmer/products/${productId}`);
      setStatusMsg('Product deactivated (soft deleted).');
      loadData();
      loadInventoryInsights(inventoryWindowDays);
    } catch (err) {
      setErrorMsg(extractApiError(err, 'Could not delete product.').message);
    }
  };

  const handleAdjustStock = async (e) => {
    e.preventDefault();
    setErrorMsg('');
    setStatusMsg('');
    try {
      await apiClient.patch(`/farmer/products/${stockEdit.productId}/stock`, {
        type: stockEdit.type,
        quantityChange: Number(stockEdit.quantityChange),
        note: stockEdit.note.trim(),
      });
      setStockEdit({
        productId: null,
        productName: '',
        type: 'RESTOCK',
        quantityChange: '',
        note: '',
        isEstimatedSuggestion: false,
      });
      setStatusMsg('Stock updated.');
      loadData();
      loadInventoryInsights(inventoryWindowDays);
    } catch (err) {
      setErrorMsg(extractApiError(err, 'Could not update stock.').message);
    }
  };

  const handlePrepareSuggestedRestock = (draft) => {
    setStockEdit(draft);
    setStatusMsg(
      draft.isEstimatedSuggestion
        ? `Prepared suggested restock (+${draft.quantityChange}) for ${draft.productName}. Review and approve below before stock changes.`
        : `Opened stock adjustment for ${draft.productName}. Enter quantity and approve below.`
    );
  };

  const handleAnalyzeListing = async (targetProduct = null) => {
    setListingError('');
    setListingLoading(true);
    try {
      const payload = targetProduct
        ? {
            productId: targetProduct.id,
            name: targetProduct.name,
            categoryId: targetProduct.categoryId,
            description: targetProduct.description || '',
            farmingType: targetProduct.farmingType || 'CONVENTIONAL',
            unit: targetProduct.unit || 'KG',
            location: targetProduct.location || '',
          }
        : {
            productId: editingId || null,
            name: form.name.trim(),
            categoryId: form.categoryId || null,
            description: form.description.trim(),
            farmingType: form.farmingType,
            unit: form.unit,
            location: form.location.trim(),
            imageCount: editingId && imagePanel.productId === editingId ? imagePanel.images.length : undefined,
          };
      const data = await analyzeProductListing(payload);
      setListingAnalysis(data);
    } catch (err) {
      setListingError(extractApiError(err, 'Could not analyze listing right now.').message);
    } finally {
      setListingLoading(false);
    }
  };

  const handleApplyListingText = (analysis) => {
    setForm((prev) => ({
      ...prev,
      name: analysis.suggestedTitle || prev.name,
      description: analysis.suggestedDescription || prev.description,
    }));
    setStatusMsg('Applied suggested title and description to the form. Review carefully before saving.');
  };

  const handleApplyListingCategory = (catId, catName) => {
    setForm((prev) => ({ ...prev, categoryId: catId }));
    setStatusMsg(`Selected suggested category "${catName}". Review before saving.`);
  };

  const openImages = async (productId) => {
    try {
      const images = await fetchProductImages(productId);
      setImagePanel({ productId, images });
    } catch (err) {
      setErrorMsg(extractApiError(err, 'Could not load product images.').message);
    }
  };

  const handleUploadImage = async (e) => {
    e.preventDefault();
    if (!selectedFile || !imagePanel.productId) return;
    setErrorMsg('');
    setStatusMsg('');
    try {
      await uploadProductImage(imagePanel.productId, selectedFile, isPrimaryImage);
      setSelectedFile(null);
      setStatusMsg('Image uploaded.');
      await openImages(imagePanel.productId);
    } catch (err) {
      setErrorMsg(extractApiError(err, 'Image upload failed (only PNG/JPG/WEBP under 5MB allowed).').message);
    }
  };

  const handleSetPrimaryImage = async (productId, imageId) => {
    setErrorMsg('');
    setStatusMsg('');
    setUpdatingImageId(imageId);
    setUpdatingImageAction('primary');
    try {
      await setPrimaryProductImage(productId, imageId);
      setStatusMsg('Primary product image updated.');
      await openImages(productId);
    } catch (err) {
      setErrorMsg(extractApiError(err, 'Could not update primary image.').message);
    } finally {
      setUpdatingImageId(null);
      setUpdatingImageAction(null);
    }
  };

  const handleReplaceImage = async (productId, imageId, file) => {
    if (!productId || !imageId || updatingImageId) return;
    setErrorMsg('');
    setStatusMsg('');

    const validation = validateProductImageFile(file);
    if (!validation.valid) {
      setErrorMsg(validation.message);
      return;
    }

    setUpdatingImageId(imageId);
    setUpdatingImageAction('replace');
    try {
      await replaceProductImage(productId, imageId, file);
      setStatusMsg('Product image replaced.');
      await openImages(productId);
    } catch (err) {
      setErrorMsg(extractApiError(err, 'Image replacement failed (only PNG/JPG/WEBP under 5MB allowed).').message);
    } finally {
      setUpdatingImageId(null);
      setUpdatingImageAction(null);
    }
  };

  const handleDeleteImage = async (productId, imageId) => {
    setErrorMsg('');
    setStatusMsg('');
    setUpdatingImageId(imageId);
    setUpdatingImageAction('delete');
    try {
      await deleteProductImage(productId, imageId);
      setStatusMsg('Image deleted.');
      await openImages(productId);
    } catch (err) {
      setErrorMsg(extractApiError(err, 'Could not delete image.').message);
    } finally {
      setUpdatingImageId(null);
      setUpdatingImageAction(null);
    }
  };

  return (
    <div className="form-stack" style={{ gap: '1.5rem' }}>
      <h1>My Farm Products</h1>

      {statusMsg && <div className="alert alert-success" role="status">{statusMsg}</div>}
      {errorMsg && <div className="alert alert-error" role="alert">{errorMsg}</div>}

      <FarmerInventoryAssistantSection
        insights={inventoryInsights}
        windowDays={inventoryWindowDays}
        onWindowChange={setInventoryWindowDays}
        loading={inventoryLoading}
        error={inventoryError}
        onPrepareRestock={handlePrepareSuggestedRestock}
      />

      <section className="card">
        <h2>{editingId ? 'Edit Product' : 'Add New Product'}</h2>
        <form onSubmit={handleSaveProduct} className="form-stack">
          <div className="grid-2">
            <FormField
              label="Category"
              name="categoryId"
              as="select"
              value={form.categoryId}
              onChange={(e) => setForm((p) => ({ ...p, categoryId: e.target.value }))}
              error={fieldErrors.categoryId}
              required
            >
              {categories.map((cat) => (
                <option key={cat.id} value={cat.id}>
                  {cat.name}
                </option>
              ))}
            </FormField>
            <FormField
              label="Product Name"
              name="name"
              value={form.name}
              onChange={(e) => setForm((p) => ({ ...p, name: e.target.value }))}
              error={fieldErrors.name}
              required
            />
          </div>

          <FormField
            label="Description"
            name="description"
            as="textarea"
            value={form.description}
            onChange={(e) => setForm((p) => ({ ...p, description: e.target.value }))}
            error={fieldErrors.description}
          />

          <div className="grid-4">
            <FormField
              label="Price (INR)"
              name="price"
              type="number"
              step="0.01"
              min="0.01"
              value={form.price}
              onChange={(e) => setForm((p) => ({ ...p, price: e.target.value }))}
              error={fieldErrors.price}
              required
            />
            <FormField
              label="Unit"
              name="unit"
              as="select"
              value={form.unit}
              onChange={(e) => setForm((p) => ({ ...p, unit: e.target.value }))}
            >
              <option value="KG">KG</option>
              <option value="GRAM">GRAM</option>
              <option value="LITRE">LITRE</option>
              <option value="PACKET">PACKET</option>
              <option value="PIECE">PIECE</option>
            </FormField>
            {!editingId && (
              <FormField
                label="Initial Stock"
                name="availableQuantity"
                type="number"
                step="0.01"
                min="0"
                value={form.availableQuantity}
                onChange={(e) => setForm((p) => ({ ...p, availableQuantity: e.target.value }))}
                error={fieldErrors.availableQuantity}
                required
              />
            )}
            <FormField
              label="Farming Type"
              name="farmingType"
              as="select"
              value={form.farmingType}
              onChange={(e) => setForm((p) => ({ ...p, farmingType: e.target.value }))}
            >
              <option value="ORGANIC">ORGANIC</option>
              <option value="CONVENTIONAL">CONVENTIONAL</option>
            </FormField>
          </div>

          <div className="grid-3">
            <FormField
              label="Harvest Date"
              name="harvestDate"
              type="date"
              value={form.harvestDate}
              onChange={(e) => setForm((p) => ({ ...p, harvestDate: e.target.value }))}
              error={fieldErrors.harvestDate}
            />
            <FormField
              label="Expiry Date"
              name="expiryDate"
              type="date"
              value={form.expiryDate}
              onChange={(e) => setForm((p) => ({ ...p, expiryDate: e.target.value }))}
              hint="Required for perishable categories like Dairy"
              error={fieldErrors.expiryDate}
            />
            <FormField
              label="Origin Location"
              name="location"
              value={form.location}
              onChange={(e) => setForm((p) => ({ ...p, location: e.target.value }))}
            />
          </div>

          <div style={{ display: 'flex', gap: '0.5rem', flexWrap: 'wrap' }}>
            <button type="submit" className="btn btn-primary">
              {editingId ? 'Save Changes' : 'Create Product'}
            </button>
            <button
              type="button"
              className="btn btn-outline"
              disabled={listingLoading}
              onClick={() => handleAnalyzeListing(null)}
            >
              {listingLoading ? 'Analyzing...' : 'Listing Assistant Check'}
            </button>
            {editingId && (
              <button
                type="button"
                className="btn btn-ghost"
                onClick={() => {
                  setEditingId(null);
                  setListingAnalysis(null);
                  setListingError('');
                  setForm({ ...EMPTY_PRODUCT, categoryId: categories[0]?.id || '' });
                }}
              >
                Cancel Edit
              </button>
            )}
          </div>
        </form>

        <FarmerListingAssistantPanel
          analysis={listingAnalysis}
          loading={listingLoading}
          error={listingError}
          onApplyTextSuggestion={handleApplyListingText}
          onApplyCategorySuggestion={handleApplyListingCategory}
          onDismiss={() => {
            setListingAnalysis(null);
            setListingError('');
          }}
        />
      </section>

      {stockEdit.productId && (
        <section className="card">
          <h2>
            {stockEdit.productName ? `Adjust Stock — ${stockEdit.productName}` : 'Adjust Stock'}
          </h2>
          {stockEdit.isEstimatedSuggestion && (
            <div className="alert alert-info" role="status">
              <strong>Farmer Approval Required:</strong> This quantity is an estimated suggestion based on historical demand. Review and adjust if needed before clicking <strong>Approve &amp; Apply Stock Update</strong>.
            </div>
          )}
          <form onSubmit={handleAdjustStock} className="form-stack">
            <div className="grid-3">
              <FormField
                label="Type"
                name="type"
                as="select"
                value={stockEdit.type}
                onChange={(e) => setStockEdit((p) => ({ ...p, type: e.target.value }))}
              >
                <option value="RESTOCK">RESTOCK (+)</option>
                <option value="ADJUSTMENT">ADJUSTMENT (+/-)</option>
              </FormField>
              <FormField
                label="Quantity Change"
                name="quantityChange"
                type="number"
                step="0.01"
                value={stockEdit.quantityChange}
                onChange={(e) => setStockEdit((p) => ({ ...p, quantityChange: e.target.value }))}
                required
              />
              <FormField
                label="Note"
                name="note"
                value={stockEdit.note}
                onChange={(e) => setStockEdit((p) => ({ ...p, note: e.target.value }))}
              />
            </div>
            <div style={{ display: 'flex', gap: '0.5rem', flexWrap: 'wrap' }}>
              <button type="submit" className="btn btn-primary">
                {stockEdit.isEstimatedSuggestion ? 'Approve & Apply Stock Update' : 'Apply Stock Update'}
              </button>
              <button
                type="button"
                className="btn btn-ghost"
                onClick={() =>
                  setStockEdit({
                    productId: null,
                    productName: '',
                    type: 'RESTOCK',
                    quantityChange: '',
                    note: '',
                    isEstimatedSuggestion: false,
                  })
                }
              >
                Close
              </button>
            </div>
          </form>
        </section>
      )}

      <FarmerProductImagesPanel
        productId={imagePanel.productId}
        images={imagePanel.images}
        isPrimaryImage={isPrimaryImage}
        onPrimaryToggle={setIsPrimaryImage}
        onFileChange={setSelectedFile}
        onUpload={handleUploadImage}
        onReplace={handleReplaceImage}
        onSetPrimary={handleSetPrimaryImage}
        onDelete={handleDeleteImage}
        onClose={() => setImagePanel({ productId: null, images: [] })}
        updatingImageId={updatingImageId}
        updatingImageAction={updatingImageAction}
      />

      <section className="card table-container">
        <h2 id="farmer-products-list">Product Inventory ({products.length})</h2>
        <div className="table-wrapper" tabIndex={0} role="region" aria-labelledby="farmer-products-list">
          <table className="data-table">
            <thead>
              <tr>
                <th scope="col">Name</th>
                <th scope="col">Category</th>
                <th scope="col">Price</th>
                <th scope="col">Stock</th>
                <th scope="col">Approval</th>
                <th scope="col">Active</th>
                <th scope="col">Actions</th>
              </tr>
            </thead>
            <tbody>
              {products.map((p) => (
                <tr key={p.id}>
                  <th scope="row" data-label="Name">{p.name}</th>
                  <td data-label="Category">{p.categoryName}</td>
                  <td data-label="Price">{formatCurrency(p.price)} / {p.unit}</td>
                  <td data-label="Stock">{p.availableQuantity}</td>
                  <td data-label="Approval"><StatusBadge status={p.approvalStatus} /></td>
                  <td data-label="Active">{p.active ? 'Yes' : 'No'}</td>
                  <td data-label="Actions">
                    <div style={{ display: 'flex', gap: '0.35rem', flexWrap: 'wrap' }}>
                      <button type="button" className="btn btn-outline btn-sm" onClick={() => startEdit(p)}>Edit</button>
                      <button
                        type="button"
                        className="btn btn-outline btn-sm"
                        onClick={() => {
                          startEdit(p);
                          handleAnalyzeListing(p);
                        }}
                      >
                        AI Check
                      </button>
                      <button
                        type="button"
                        className="btn btn-outline btn-sm"
                        onClick={() =>
                          setStockEdit({
                            productId: p.id,
                            productName: p.name,
                            type: 'RESTOCK',
                            quantityChange: '10',
                            note: '',
                            isEstimatedSuggestion: false,
                          })
                        }
                      >
                        Stock
                      </button>
                      <button type="button" className="btn btn-outline btn-sm" onClick={() => openImages(p.id)}>Images</button>
                      {p.active && (
                        <button type="button" className="btn btn-danger btn-sm" onClick={() => handleSoftDelete(p.id)}>
                          Deactivate
                        </button>
                      )}
                    </div>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </section>
    </div>
  );
}
