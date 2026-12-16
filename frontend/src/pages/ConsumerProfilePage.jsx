import { useEffect, useState } from 'react';
import apiClient, { extractApiError, formatDateTime } from '../api/client';
import FormField from '../components/FormField';
import StatusBadge from '../components/StatusBadge';

export default function ConsumerProfilePage() {
  const [profile, setProfile] = useState({ fullName: '', email: '', phone: '' });
  const [passwords, setPasswords] = useState({ currentPassword: '', newPassword: '' });
  const [addresses, setAddresses] = useState([]);
  const [complaints, setComplaints] = useState([]);
  const [statusMsg, setStatusMsg] = useState('');
  const [errorMsg, setErrorMsg] = useState('');
  const [fieldErrors, setFieldErrors] = useState({});

  const loadAll = async () => {
    try {
      const [profRes, addrRes, compRes] = await Promise.all([
        apiClient.get('/consumer/profile'),
        apiClient.get('/consumer/addresses'),
        apiClient.get('/consumer/complaints', { params: { page: 0, size: 10 } }),
      ]);
      setProfile({
        fullName: profRes.data.fullName || '',
        email: profRes.data.email || '',
        phone: profRes.data.phone || '',
      });
      setAddresses(addrRes.data || []);
      setComplaints(compRes.data?.content || []);
    } catch (err) {
      setErrorMsg(extractApiError(err, 'Could not load profile details.').message);
    }
  };

  useEffect(() => {
    loadAll();
  }, []);

  const handleSaveProfile = async (e) => {
    e.preventDefault();
    setStatusMsg('');
    setErrorMsg('');
    setFieldErrors({});
    try {
      await apiClient.put('/consumer/profile', {
        fullName: profile.fullName.trim(),
        phone: profile.phone.trim(),
      });
      setStatusMsg('Profile updated successfully.');
    } catch (err) {
      const parsed = extractApiError(err, 'Could not update profile.');
      setErrorMsg(parsed.message);
      setFieldErrors(parsed.fieldErrors);
    }
  };

  const handleChangePassword = async (e) => {
    e.preventDefault();
    setStatusMsg('');
    setErrorMsg('');
    setFieldErrors({});
    try {
      const { data } = await apiClient.patch('/consumer/profile/password', passwords);
      setPasswords({ currentPassword: '', newPassword: '' });
      setStatusMsg(data.message || 'Password changed successfully.');
    } catch (err) {
      const parsed = extractApiError(err, 'Could not change password.');
      setErrorMsg(parsed.message);
      setFieldErrors(parsed.fieldErrors);
    }
  };

  const handleSetDefaultAddress = async (addressId) => {
    try {
      await apiClient.patch(`/consumer/addresses/${addressId}/default`);
      loadAll();
    } catch (err) {
      setErrorMsg(extractApiError(err, 'Could not update default address.').message);
    }
  };

  const handleDeleteAddress = async (addressId) => {
    try {
      await apiClient.delete(`/consumer/addresses/${addressId}`);
      loadAll();
    } catch (err) {
      setErrorMsg(extractApiError(err, 'Could not delete address.').message);
    }
  };

  return (
    <div className="form-stack" style={{ gap: '1.5rem' }}>
      <h1>Consumer Profile &amp; Security</h1>

      {statusMsg && <div className="alert alert-success" role="status">{statusMsg}</div>}
      {errorMsg && <div className="alert alert-error" role="alert">{errorMsg}</div>}

      <div className="grid-2">
        <section className="card">
          <h2>Personal Details</h2>
          <form onSubmit={handleSaveProfile} className="form-stack">
            <FormField label="Email Address" name="email" value={profile.email} disabled />
            <FormField
              label="Full Name"
              name="fullName"
              value={profile.fullName}
              onChange={(e) => setProfile((prev) => ({ ...prev, fullName: e.target.value }))}
              autoComplete="name"
              error={fieldErrors.fullName}
              required
            />
            <FormField
              label="Mobile Number"
              name="phone"
              type="tel"
              value={profile.phone}
              onChange={(e) => setProfile((prev) => ({ ...prev, phone: e.target.value }))}
              autoComplete="tel"
              hint="10-digit Indian mobile number"
              error={fieldErrors.phone}
              required
            />
            <button type="submit" className="btn btn-primary">Save Profile</button>
          </form>
        </section>

        <section className="card">
          <h2>Change Password</h2>
          <form onSubmit={handleChangePassword} className="form-stack">
            <FormField
              label="Current Password"
              name="currentPassword"
              type="password"
              value={passwords.currentPassword}
              onChange={(e) => setPasswords((prev) => ({ ...prev, currentPassword: e.target.value }))}
              autoComplete="current-password"
              error={fieldErrors.currentPassword}
              required
            />
            <FormField
              label="New Password"
              name="newPassword"
              type="password"
              value={passwords.newPassword}
              onChange={(e) => setPasswords((prev) => ({ ...prev, newPassword: e.target.value }))}
              autoComplete="new-password"
              hint="8–72 characters with at least one letter and one digit"
              error={fieldErrors.newPassword}
              required
            />
            <button type="submit" className="btn btn-accent">Update Password</button>
          </form>
        </section>
      </div>

      <section className="card">
        <h2>Saved Delivery Addresses</h2>
        {addresses.length === 0 ? (
          <p style={{ margin: 0 }}>No saved addresses yet. You can add one during checkout.</p>
        ) : (
          <div className="grid-2">
            {addresses.map((addr) => (
              <div key={addr.id} className="card">
                <div style={{ display: 'flex', justifyContent: 'space-between', gap: '0.5rem' }}>
                  <strong>{addr.label || 'Address'} — {addr.recipientName}</strong>
                  {addr.defaultAddress && <span className="badge badge-green">Default</span>}
                </div>
                <p style={{ marginBlock: '0.35rem', fontSize: '0.88rem' }}>
                  {addr.addressLine1}, {addr.city}, {addr.state} - {addr.pincode} ({addr.phone})
                </p>
                <div style={{ display: 'flex', gap: '0.5rem' }}>
                  {!addr.defaultAddress && (
                    <button
                      type="button"
                      className="btn btn-outline btn-sm"
                      onClick={() => handleSetDefaultAddress(addr.id)}
                    >
                      Set Default
                    </button>
                  )}
                  <button
                    type="button"
                    className="btn btn-ghost btn-sm"
                    onClick={() => handleDeleteAddress(addr.id)}
                  >
                    Delete
                  </button>
                </div>
              </div>
            ))}
          </div>
        )}
      </section>

      <section className="card">
        <h2>My Support Complaints</h2>
        {complaints.length === 0 ? (
          <p style={{ margin: 0 }}>No complaints submitted.</p>
        ) : (
          <div className="form-stack">
            {complaints.map((c) => (
              <div key={c.id} style={{ paddingTop: '0.6rem', borderTop: '1px solid var(--color-border)' }}>
                <div style={{ display: 'flex', justifyContent: 'space-between', gap: '0.5rem' }}>
                  <strong>{c.subject}</strong>
                  <StatusBadge status={c.status} />
                </div>
                <p style={{ marginBlock: '0.25rem' }}>{c.description}</p>
                {c.adminResponse && (
                  <p style={{ marginBlock: '0.25rem', color: 'var(--color-green-800)' }}>
                    <strong>Admin Response:</strong> {c.adminResponse}
                  </p>
                )}
                <small style={{ color: 'var(--color-text-muted)' }}>{formatDateTime(c.createdAt)}</small>
              </div>
            ))}
          </div>
        )}
      </section>
    </div>
  );
}
