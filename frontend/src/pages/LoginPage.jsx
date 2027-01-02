import { useState } from 'react';
import { Link, useLocation, useNavigate } from 'react-router-dom';
import { extractApiError } from '../api/client';
import { useAuth } from '../context/AuthContext';
import { useBackendWarmup } from '../hooks/useBackendWarmup';
import { BACKEND_WARMUP_STATUS } from '../utils/backendWarmup';
import FormField from '../components/FormField';
import ServerConnectionBanner from '../components/ServerConnectionBanner';

export default function LoginPage() {
  const { login } = useAuth();
  const {
    status: serverStatus,
    message: serverMessage,
    retry: retryServerCheck,
    invalidate: invalidateServerWarmup,
  } = useBackendWarmup();
  const navigate = useNavigate();
  const location = useLocation();

  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [errorMsg, setErrorMsg] = useState('');
  const [fieldErrors, setFieldErrors] = useState({});
  const [submitting, setSubmitting] = useState(false);

  const isServerReady = serverStatus === BACKEND_WARMUP_STATUS.READY;

  const handleSubmit = async (e) => {
    e.preventDefault();
    if (!isServerReady || submitting) {
      return;
    }

    setErrorMsg('');
    setFieldErrors({});
    setSubmitting(true);

    try {
      const user = await login(email.trim(), password);
      const from = location.state?.from?.pathname;
      if (from && from !== '/login') {
        navigate(from, { replace: true });
      } else if (user.role === 'FARMER') {
        navigate('/farmer/dashboard', { replace: true });
      } else if (user.role === 'ADMIN') {
        navigate('/admin/dashboard', { replace: true });
      } else {
        navigate('/consumer/dashboard', { replace: true });
      }
    } catch (err) {
      if (err?.code === 'ECONNABORTED' || !err?.response) {
        invalidateServerWarmup();
        retryServerCheck();
      }
      const parsed = extractApiError(err, 'Invalid email or password.');
      setErrorMsg(parsed.message);
      setFieldErrors(parsed.fieldErrors);
    } finally {
      setSubmitting(false);
    }
  };

  const submitLabel = submitting
    ? 'Signing in...'
    : !isServerReady
      ? serverStatus === BACKEND_WARMUP_STATUS.UNAVAILABLE
        ? 'Server Unavailable'
        : 'Waiting for server...'
      : 'Sign In';

  return (
    <div style={{ maxWidth: '460px', marginInline: 'auto' }}>
      <div className="card">
        <h1>Sign In to AgriConnect</h1>
        <p style={{ color: 'var(--color-text-muted)' }}>
          Access your consumer cart, farmer store, or admin workspace.
        </p>

        <ServerConnectionBanner
          status={serverStatus}
          message={serverMessage}
          onRetry={retryServerCheck}
        />

        {errorMsg && (
          <div className="alert alert-error" role="alert" aria-live="polite">
            {errorMsg}
          </div>
        )}

        <form onSubmit={handleSubmit} className="form-stack" noValidate>
          <FormField
            label="Email Address"
            name="email"
            type="email"
            value={email}
            onChange={(e) => setEmail(e.target.value)}
            autoComplete="username"
            placeholder="name@example.com"
            error={fieldErrors.email}
            required
          />

          <FormField
            label="Password"
            name="password"
            type="password"
            value={password}
            onChange={(e) => setPassword(e.target.value)}
            autoComplete="current-password"
            placeholder="Enter your password"
            error={fieldErrors.password}
            required
          />

          <button
            type="submit"
            className="btn btn-primary"
            disabled={!isServerReady || submitting}
          >
            {submitLabel}
          </button>
        </form>

        <p style={{ marginTop: '1.25rem', marginBottom: 0, fontSize: '0.92rem' }}>
          New to AgriConnect? <Link to="/register">Create a Consumer or Farmer account</Link>
        </p>
      </div>
    </div>
  );
}
