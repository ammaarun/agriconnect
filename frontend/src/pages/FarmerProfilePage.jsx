import { useEffect, useState } from 'react';
import apiClient, { extractApiError } from '../api/client';
import FormField from '../components/FormField';
import StatusBadge from '../components/StatusBadge';

export default function FarmerProfilePage() {
  const [form, setForm] = useState({
    fullName: '',
    email: '',
    phone: '',
    farmName: '',
    farmDescription: '',
    addressLine: '',
    city: '',
    district: '',
    state: '',
    pincode: '',
    approvalStatus: '',
    rejectionReason: '',
  });
  const [fieldErrors, setFieldErrors] = useState({});
  const [statusMsg, setStatusMsg] = useState('');
  const [errorMsg, setErrorMsg] = useState('');

  useEffect(() => {
    apiClient
      .get('/farmer/profile')
      .then((res) => {
        const d = res.data;
        setForm({
          fullName: d.fullName || '',
          email: d.email || '',
          phone: d.phone || '',
          farmName: d.farmName || '',
          farmDescription: d.farmDescription || '',
          addressLine: d.addressLine || '',
          city: d.city || '',
          district: d.district || '',
          state: d.state || '',
          pincode: d.pincode || '',
          approvalStatus: d.approvalStatus || '',
          rejectionReason: d.rejectionReason || '',
        });
      })
      .catch((err) => setErrorMsg(extractApiError(err, 'Could not load farm profile.').message));
  }, []);

  const handleSubmit = async (e) => {
    e.preventDefault();
    setStatusMsg('');
    setErrorMsg('');
    setFieldErrors({});
    try {
      await apiClient.put('/farmer/profile', {
        fullName: form.fullName.trim(),
        phone: form.phone.trim(),
        farmName: form.farmName.trim(),
        farmDescription: form.farmDescription.trim(),
        addressLine: form.addressLine.trim(),
        city: form.city.trim(),
        district: form.district.trim(),
        state: form.state.trim(),
        pincode: form.pincode.trim() || null,
      });
      setStatusMsg('Farm profile saved.');
    } catch (err) {
      const parsed = extractApiError(err, 'Could not save farm profile.');
      setErrorMsg(parsed.message);
      setFieldErrors(parsed.fieldErrors);
    }
  };

  return (
    <div className="form-stack" style={{ maxWidth: '720px' }}>
      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', flexWrap: 'wrap', gap: '0.5rem' }}>
        <h1 style={{ margin: 0 }}>Farm Profile</h1>
        {form.approvalStatus && <StatusBadge status={form.approvalStatus} />}
      </div>

      {form.rejectionReason && (
        <div className="alert alert-error">
          <strong>Rejection Note:</strong> {form.rejectionReason}
        </div>
      )}
      {statusMsg && <div className="alert alert-success" role="status">{statusMsg}</div>}
      {errorMsg && <div className="alert alert-error" role="alert">{errorMsg}</div>}

      <form onSubmit={handleSubmit} className="card form-stack">
        <div className="grid-2">
          <FormField label="Email" name="email" value={form.email} disabled />
          <FormField
            label="Full Name"
            name="fullName"
            value={form.fullName}
            onChange={(e) => setForm((p) => ({ ...p, fullName: e.target.value }))}
            error={fieldErrors.fullName}
            required
          />
        </div>
        <div className="grid-2">
          <FormField
            label="Mobile Number"
            name="phone"
            type="tel"
            value={form.phone}
            onChange={(e) => setForm((p) => ({ ...p, phone: e.target.value }))}
            hint="10-digit Indian mobile number"
            error={fieldErrors.phone}
            required
          />
          <FormField
            label="Farm Name"
            name="farmName"
            value={form.farmName}
            onChange={(e) => setForm((p) => ({ ...p, farmName: e.target.value }))}
            error={fieldErrors.farmName}
            required
          />
        </div>
        <FormField
          label="Farm Description"
          name="farmDescription"
          as="textarea"
          value={form.farmDescription}
          onChange={(e) => setForm((p) => ({ ...p, farmDescription: e.target.value }))}
          error={fieldErrors.farmDescription}
        />
        <FormField
          label="Address Line"
          name="addressLine"
          value={form.addressLine}
          onChange={(e) => setForm((p) => ({ ...p, addressLine: e.target.value }))}
          error={fieldErrors.addressLine}
        />
        <div className="grid-2">
          <FormField
            label="City / Village"
            name="city"
            value={form.city}
            onChange={(e) => setForm((p) => ({ ...p, city: e.target.value }))}
            error={fieldErrors.city}
            required
          />
          <FormField
            label="District"
            name="district"
            value={form.district}
            onChange={(e) => setForm((p) => ({ ...p, district: e.target.value }))}
            error={fieldErrors.district}
          />
        </div>
        <div className="grid-2">
          <FormField
            label="State"
            name="state"
            value={form.state}
            onChange={(e) => setForm((p) => ({ ...p, state: e.target.value }))}
            error={fieldErrors.state}
            required
          />
          <FormField
            label="Pincode"
            name="pincode"
            value={form.pincode}
            onChange={(e) => setForm((p) => ({ ...p, pincode: e.target.value }))}
            hint="6-digit Indian pincode"
            error={fieldErrors.pincode}
          />
        </div>
        <button type="submit" className="btn btn-primary" style={{ alignSelf: 'flex-start' }}>
          Save Farm Profile
        </button>
      </form>
    </div>
  );
}
