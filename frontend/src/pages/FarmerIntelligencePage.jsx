import { useCallback, useEffect, useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import apiClient, { extractApiError } from '../api/client';
import {
  getFarmerIntelligenceOverview,
  getFarmerInventoryInsights,
  getFarmerSalesAnalytics,
} from '../api/farmerIntelligence';
import FarmerAssistantPanel from '../components/FarmerAssistantPanel';
import FarmerIntelligenceSection from '../components/FarmerIntelligenceSection';
import FarmerInventoryAssistantSection from '../components/FarmerInventoryAssistantSection';
import FarmerSalesInsightsSection from '../components/FarmerSalesInsightsSection';
import StatusBadge from '../components/StatusBadge';

const TABS = [
  { id: 'ALL', label: 'All Insights' },
  { id: 'OVERVIEW', label: 'Overview' },
  { id: 'INVENTORY', label: 'Inventory Assistant' },
  { id: 'SALES', label: 'Sales Analytics' },
  { id: 'ASSISTANT', label: 'AI Assistant' },
];

export default function FarmerIntelligencePage() {
  const navigate = useNavigate();
  const [activeTab, setActiveTab] = useState('ALL');
  const [overview, setOverview] = useState(null);
  const [overviewLoading, setOverviewLoading] = useState(true);
  const [overviewError, setOverviewError] = useState('');

  const [inventoryWindowDays, setInventoryWindowDays] = useState(30);
  const [inventoryInsights, setInventoryInsights] = useState(null);
  const [inventoryLoading, setInventoryLoading] = useState(true);
  const [inventoryError, setInventoryError] = useState('');

  const [salesWindowDays, setSalesWindowDays] = useState(30);
  const [salesAnalytics, setSalesAnalytics] = useState(null);
  const [salesLoading, setSalesLoading] = useState(true);
  const [salesError, setSalesError] = useState('');

  const [approvalStatus, setApprovalStatus] = useState(null);

  const loadOverview = useCallback(async () => {
    setOverviewLoading(true);
    setOverviewError('');
    try {
      const [overviewData, dashRes] = await Promise.allSettled([
        getFarmerIntelligenceOverview(),
        apiClient.get('/farmer/dashboard'),
      ]);
      if (overviewData.status === 'fulfilled') {
        setOverview(overviewData.value);
        setApprovalStatus(overviewData.value.approvalStatus);
      } else {
        setOverviewError(extractApiError(overviewData.reason, 'Could not load Farmer Intelligence overview.').message);
      }
      if (dashRes.status === 'fulfilled' && !approvalStatus) {
        setApprovalStatus(dashRes.value.data?.approvalStatus || null);
      }
    } finally {
      setOverviewLoading(false);
    }
  }, [approvalStatus]);

  const loadInventory = useCallback(async (days) => {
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

  const loadSales = useCallback(async (days) => {
    setSalesLoading(true);
    setSalesError('');
    try {
      const data = await getFarmerSalesAnalytics(days);
      setSalesAnalytics(data);
    } catch (err) {
      setSalesError(extractApiError(err, 'Could not load Sales Analytics.').message);
    } finally {
      setSalesLoading(false);
    }
  }, []);

  useEffect(() => {
    loadOverview();
  }, [loadOverview]);

  useEffect(() => {
    loadInventory(inventoryWindowDays);
  }, [loadInventory, inventoryWindowDays]);

  useEffect(() => {
    loadSales(salesWindowDays);
  }, [loadSales, salesWindowDays]);

  const handleReviewRestock = (draft) => {
    navigate('/farmer/products', { state: { restockDraft: draft } });
  };

  const showSection = (id) => activeTab === 'ALL' || activeTab === id;

  return (
    <div className="form-stack intelligence-hub">
      <div className="page-header-row">
        <div>
          <h1 className="page-title">Farmer Intelligence &amp; AI Assistant</h1>
          <div style={{ display: 'flex', alignItems: 'center', gap: '0.5rem', flexWrap: 'wrap', marginTop: '0.25rem' }}>
            <span className="intelligence-subtitle" style={{ margin: 0 }}>
              Real-time analytics, inventory advisories, verified sales performance, and Meko-backed guidance.
            </span>
            {approvalStatus && <StatusBadge status={approvalStatus} />}
          </div>
        </div>
        <div className="sales-tab-group">
          <Link to="/farmer/products" className="btn btn-primary btn-sm">
            Listing Assistant &amp; Stock
          </Link>
          <Link to="/farmer/orders" className="btn btn-outline btn-sm">
            Farm Orders
          </Link>
          <Link to="/farmer/marketing" className="btn btn-outline btn-sm">
            Marketing AI
          </Link>
        </div>
      </div>

      <nav className="intelligence-hub-tabs" role="tablist" aria-label="Farmer Intelligence sections">
        {TABS.map((tab) => (
          <button
            key={tab.id}
            type="button"
            role="tab"
            aria-selected={activeTab === tab.id}
            className={`btn btn-sm ${activeTab === tab.id ? 'btn-primary' : 'btn-outline'}`}
            onClick={() => setActiveTab(tab.id)}
          >
            {tab.label}
          </button>
        ))}
      </nav>

      {showSection('OVERVIEW') && (
        <FarmerIntelligenceSection
          overview={overview}
          loading={overviewLoading}
          error={overviewError}
        />
      )}

      {showSection('INVENTORY') && (
        <FarmerInventoryAssistantSection
          insights={inventoryInsights}
          windowDays={inventoryWindowDays}
          onWindowChange={setInventoryWindowDays}
          loading={inventoryLoading}
          error={inventoryError}
          onPrepareRestock={handleReviewRestock}
        />
      )}

      {showSection('SALES') && (
        <FarmerSalesInsightsSection
          analytics={salesAnalytics}
          windowDays={salesWindowDays}
          onWindowChange={setSalesWindowDays}
          loading={salesLoading}
          error={salesError}
        />
      )}

      {showSection('ASSISTANT') && <FarmerAssistantPanel />}

      <section className="card">
        <div className="card-header" style={{ marginBottom: 0 }}>
          <div>
            <h2 style={{ margin: 0 }}>Product Listing Assistant</h2>
            <p className="intelligence-subtitle">
              Audit product quality scores, get clear title/description/category/keyword suggestions, and review edits before saving.
            </p>
          </div>
          <Link to="/farmer/products" className="btn btn-primary btn-sm">
            Open Product Listing Assistant
          </Link>
        </div>
      </section>
    </div>
  );
}
