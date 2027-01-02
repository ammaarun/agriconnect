import { useState } from 'react';
import { Link } from 'react-router-dom';
import { extractApiError } from '../api/client';
import { useAuth } from '../context/AuthContext';
import { useBackendWarmup } from '../hooks/useBackendWarmup';
import { BACKEND_WARMUP_STATUS } from '../utils/backendWarmup';
import FormField from '../components/FormField';
import ServerConnectionBanner from '../components/ServerConnectionBanner';

const INITIAL_CONSUMER = {
  fullName: '',
  email: '',
  password: '',
  phone: '',
};

const INITIAL_FARMER = {
  fullName: '',
  email: '',
  password: '',
  phone: '',
  farmName: '',
  farmDescription: '',
  addressLine: '',
  city: '',
  district: '',
  state: '',
  pincode: '',
};

export default function RegisterPage() {
  const { registerConsumer, registerFarmer } = useAuth();
  const {
    status: serverStatus,
    message: serverMessage,
    retry: retryServerCheck,
    invalidate: invalidateServerWarmup,
  } = useBackendWarmup();
  const [accountType, setAccountType] = useState('CONSUMER');
  const [consumerForm, setConsumerForm] = useState(INITIAL_CONSUMER);
  const [farmerForm, setFarmerForm] = useState(INITIAL_FARMER);
  const [errorMsg, setErrorMsg] = useState('');
  const [fieldErrors, setFieldErrors] = useState({});
  const [successMsg, setSuccessMsg] = useState('');
  const [submitting, setSubmitting] = useState(false);

  const isServerReady = serverStatus === BACKEND_WARMUP_STATUS.READY;
  const form = accountType === 'CONSUMER' ? consumerForm : farmerForm;

  const updateField = (name, value) => {
    if (accountType === 'CONSUMER') {
      setConsumerForm((prev) => ({ ...prev, [name]: value }));
    } else {
      setFarmerForm((prev) => ({ ...prev, [name]: value }));
    }
  };

  const handleSubmit = async (e) => {
    e.preventDefault();
    if (!isServerReady || submitting) {
      return;
    }

    setErrorMsg('');
    setFieldErrors({});
    setSuccessMsg('');
    setSubmitting(true);

    try {
      const response =
        accountType === 'CONSUMER'
          ? await registerConsumer({
              ...consumerForm,
              fullName: consumerForm.fullName.trim(),
              email: consumerForm.email.trim(),
              phone: consumerForm.phone.trim(),
            })
          : await registerFarmer({
              ...farmerForm,
              fullName: farmerForm.fullName.trim(),
              email: farmerForm.email.trim(),
              phone: farmerForm.phone.trim(),
              farmName: farmerForm.farmName.trim(),
              city: farmerForm.city.trim(),
              state: farmerForm.state.trim(),
              pincode: farmerForm.pincode.trim() || null,
            });
      setSuccessMsg(response.message || 'Registration successful! You can now sign in.');
      if (accountType === 'CONSUMER') setConsumerForm(INITIAL_CONSUMER);
      else setFarmerForm(INITIAL_FARMER);
    } catch (err) {
      if (err?.code === 'ECONNABORTED' || !err?.response) {
        invalidateServerWarmup();
        retryServerCheck();
      }
      const parsed = extractApiError(err, 'Registration failed. Please check the highlighted fields.');
      setErrorMsg(parsed.message);
      setFieldErrors(parsed.fieldErrors);
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <div style={{ maxWidth: '640px', marginInline: 'auto' }}>
      <div className="card">
        <h1>Create an AgriConnect Account</h1>
        <p style={{ color: 'var(--color-text-muted)' }}>
          Register as a Consumer to order fresh produce, or as a Farmer to sell directly from your farm.
        </p>

        <div className="tab-row" role="tablist" aria-label="Account type">
          <button
            type="button"
            role="tab"
            aria-selected={accountType === 'CONSUMER'}
            className={`chip ${accountType === 'CONSUMER' ? 'active' : ''}`}
            onClick={() => {
              setAccountType('CONSUMER');
              setFieldErrors({});
              setErrorMsg('');
            }}
          >
            Consumer Account
          </button>
          <button
            type="button"
            role="tab"
            aria-selected={accountType === 'FARMER'}
            className={`chip ${accountType === 'FARMER' ? 'active' : ''}`}
            onClick={() => {
              setAccountType('FARMER');
              setFieldErrors({});
              setErrorMsg('');
            }}
          >
            Farmer Account
          </button>
        </div>

        <ServerConnectionBanner
          status={serverStatus}
          message={serverMessage}
          readyMessage="Server is ready. You can create your account."
          onRetry={retryServerCheck}
        />

        {successMsg && (
          <div className="alert alert-success" role="status" aria-live="polite">
            {successMsg} <Link to="/login">Proceed to Sign In</Link>
          </div>
        )}

        {errorMsg && (
          <div className="alert alert-error" role="alert" aria-live="polite">
            {errorMsg}
          </div>
        )}

        <form onSubmit={handleSubmit} className="form-stack" noValidate>
          <div className="grid-2">
            <FormField
              label="Full Name"
              name="fullName"
              value={form.fullName}
              onChange={(e) => updateField('fullName', e.target.value)}
              autoComplete="name"
              error={fieldErrors.fullName}
              required
            />
            <FormField
              label="Mobile Number"
              name="phone"
              type="tel"
              value={form.phone}
              onChange={(e) => updateField('phone', e.target.value)}
              autoComplete="tel"
              hint="10-digit Indian mobile starting with 6–9"
              pattern="^[6-9][0-9]{9}$"
              error={fieldErrors.phone}
              required
            />
          </div>

          <div className="grid-2">
            <FormField
              label="Email Address"
              name="email"
              type="email"
              value={form.email}
              onChange={(e) => updateField('email', e.target.value)}
              autoComplete="email"
              error={fieldErrors.email}
              required
            />
            <FormField
              label="Password"
              name="password"
              type="password"
              value={form.password}
              onChange={(e) => updateField('password', e.target.value)}
              autoComplete="new-password"
              hint="8–72 characters with at least one letter and one digit"
              error={fieldErrors.password}
              required
            />
          </div>

          {accountType === 'FARMER' && (
            <>
              <hr style={{ width: '100%', border: 0, borderTop: '1px solid var(--color-border)' }} />
              <h2 style={{ fontSize: '1.1rem', marginBottom: 0 }}>Farm Details</h2>
              <p style={{ fontSize: '0.86rem', color: 'var(--color-text-muted)', marginTop: '-0.35rem' }}>
                New farmer accounts start as PENDING until verified by an administrator.
              </p>

              <FormField
                label="Farm Name"
                name="farmName"
                value={farmerForm.farmName}
                onChange={(e) => updateField('farmName', e.target.value)}
                error={fieldErrors.farmName}
                required
              />

              <FormField
                label="Farm Description"
                name="farmDescription"
                as="textarea"
                value={farmerForm.farmDescription}
                onChange={(e) => updateField('farmDescription', e.target.value)}
                error={fieldErrors.farmDescription}
              />

              <FormField
                label="Farm Address"
                name="addressLine"
                value={farmerForm.addressLine}
                onChange={(e) => updateField('addressLine', e.target.value)}
                autoComplete="street-address"
                error={fieldErrors.addressLine}
              />

              <div className="grid-2">
                <FormField
                  label="City / Village"
                  name="city"
                  value={farmerForm.city}
                  onChange={(e) => updateField('city', e.target.value)}
                  autoComplete="address-level2"
                  error={fieldErrors.city}
                  required
                />
                <FormField
                  label="District"
                  name="district"
                  value={farmerForm.district}
                  onChange={(e) => updateField('district', e.target.value)}
                  error={fieldErrors.district}
                />
              </div>

              <div className="grid-2">
                <FormField
                  label="State"
                  name="state"
                  value={farmerForm.state}
                  onChange={(e) => updateField('state', e.target.value)}
                  autoComplete="address-level1"
                  error={fieldErrors.state}
                  required
                />
                <FormField
                  label="Pincode"
                  name="pincode"
                  value={farmerForm.pincode}
                  onChange={(e) => updateField('pincode', e.target.value)}
                  autoComplete="postal-code"
                  hint="6-digit Indian postal code (e.g. 560001)"
                  error={fieldErrors.pincode}
                />
              </div>
            </>
          )}

          <button type="submit" className="btn btn-primary" disabled={!isServerReady || submitting}>
            {submitting
              ? 'Creating account...'
              : !isServerReady
                ? serverStatus === BACKEND_WARMUP_STATUS.UNAVAILABLE
                  ? 'Server Unavailable'
                  : 'Waiting for server...'
                : accountType === 'CONSUMER'
                  ? 'Register as Consumer'
                  : 'Register as Farmer'}
          </button>
        </form>
      </div>
    </div>
  );
}
