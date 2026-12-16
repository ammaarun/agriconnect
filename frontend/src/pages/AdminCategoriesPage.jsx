import { useCallback, useEffect, useState } from 'react';
import apiClient, { extractApiError } from '../api/client';
import FormField from '../components/FormField';

const EMPTY_CATEGORY = { name: '', description: '', imageUrl: '', active: true };

export default function AdminCategoriesPage() {
  const [categories, setCategories] = useState([]);
  const [form, setForm] = useState(EMPTY_CATEGORY);
  const [editingId, setEditingId] = useState(null);
  const [statusMsg, setStatusMsg] = useState('');
  const [errorMsg, setErrorMsg] = useState('');
  const [fieldErrors, setFieldErrors] = useState({});

  const loadCategories = useCallback(async () => {
    try {
      const { data } = await apiClient.get('/admin/categories');
      setCategories(data || []);
    } catch (err) {
      setErrorMsg(extractApiError(err, 'Could not load categories.').message);
    }
  }, []);

  useEffect(() => {
    loadCategories();
  }, [loadCategories]);

  const handleSubmit = async (e) => {
    e.preventDefault();
    setStatusMsg('');
    setErrorMsg('');
    setFieldErrors({});
    try {
      const payload = {
        name: form.name.trim(),
        description: form.description.trim() || null,
        imageUrl: form.imageUrl.trim() || null,
      };
      if (editingId) {
        await apiClient.put(`/admin/categories/${editingId}`, { ...payload, active: Boolean(form.active) });
        setStatusMsg('Category updated.');
      } else {
        await apiClient.post('/admin/categories', payload);
        setStatusMsg('Category created.');
      }
      setEditingId(null);
      setForm(EMPTY_CATEGORY);
      loadCategories();
    } catch (err) {
      const parsed = extractApiError(err, 'Could not save category.');
      setErrorMsg(parsed.message);
      setFieldErrors(parsed.fieldErrors);
    }
  };

  return (
    <div className="form-stack" style={{ gap: '1.5rem' }}>
      <h1>Manage Product Categories</h1>

      {statusMsg && <div className="alert alert-success" role="status">{statusMsg}</div>}
      {errorMsg && <div className="alert alert-error" role="alert">{errorMsg}</div>}

      <section className="card">
        <h2>{editingId ? 'Edit Category' : 'Add New Category'}</h2>
        <form onSubmit={handleSubmit} className="form-stack">
          <div className="grid-2">
            <FormField
              label="Category Name"
              name="name"
              value={form.name}
              onChange={(e) => setForm((p) => ({ ...p, name: e.target.value }))}
              error={fieldErrors.name}
              required
            />
            <FormField
              label="Image URL (Optional)"
              name="imageUrl"
              value={form.imageUrl}
              onChange={(e) => setForm((p) => ({ ...p, imageUrl: e.target.value }))}
              hint="Must start with http:// or https://"
              error={fieldErrors.imageUrl}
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
          {editingId && (
            <label style={{ fontWeight: 600, fontSize: '0.9rem' }}>
              <input
                type="checkbox"
                checked={form.active}
                onChange={(e) => setForm((p) => ({ ...p, active: e.target.checked }))}
              />{' '}
              Category active (visible publicly)
            </label>
          )}
          <div style={{ display: 'flex', gap: '0.5rem' }}>
            <button type="submit" className="btn btn-primary">
              {editingId ? 'Update Category' : 'Create Category'}
            </button>
            {editingId && (
              <button
                type="button"
                className="btn btn-ghost"
                onClick={() => {
                  setEditingId(null);
                  setForm(EMPTY_CATEGORY);
                }}
              >
                Cancel
              </button>
            )}
          </div>
        </form>
      </section>

      <section className="card table-container">
        <h2 id="admin-categories-table">All Categories ({categories.length})</h2>
        <div className="table-wrapper" tabIndex={0} role="region" aria-labelledby="admin-categories-table">
          <table className="data-table">
            <thead>
              <tr>
                <th scope="col">Name</th>
                <th scope="col">Slug</th>
                <th scope="col">Status</th>
                <th scope="col">Action</th>
              </tr>
            </thead>
            <tbody>
              {categories.map((cat) => (
                <tr key={cat.id}>
                  <th scope="row" data-label="Name">{cat.name}</th>
                  <td data-label="Slug"><code>{cat.slug}</code></td>
                  <td data-label="Status">
                    <span className={`badge ${cat.active ? 'badge-green' : 'badge-red'}`}>
                      {cat.active ? 'ACTIVE' : 'INACTIVE'}
                    </span>
                  </td>
                  <td data-label="Action">
                    <button
                      type="button"
                      className="btn btn-outline btn-sm"
                      onClick={() => {
                        setEditingId(cat.id);
                        setForm({
                          name: cat.name,
                          description: cat.description || '',
                          imageUrl: cat.imageUrl || '',
                          active: cat.active,
                        });
                      }}
                    >
                      Edit
                    </button>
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
