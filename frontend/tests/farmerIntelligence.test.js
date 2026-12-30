import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import path from 'node:path';
import {
  analyzeProductListing,
  askFarmerAssistant,
  buildRestockDraft,
  computeMaxTrendRevenue,
  FARMER_ASSISTANT_PROMPTS,
  getActiveTrendPoints,
  getHealthBadgeClass,
  getListingQualityBadgeClass,
  getPerformanceTierBadgeClass,
  getTrendDirectionBadgeClass,
} from '../src/api/farmerIntelligence.js';

const sectionSource = fs.readFileSync(
  path.resolve('src/components/FarmerIntelligenceSection.jsx'),
  'utf8'
);
const inventorySectionSource = fs.readFileSync(
  path.resolve('src/components/FarmerInventoryAssistantSection.jsx'),
  'utf8'
);
const salesSectionSource = fs.readFileSync(
  path.resolve('src/components/FarmerSalesInsightsSection.jsx'),
  'utf8'
);
const assistantPanelSource = fs.readFileSync(
  path.resolve('src/components/FarmerAssistantPanel.jsx'),
  'utf8'
);
const listingAssistantPanelSource = fs.readFileSync(
  path.resolve('src/components/FarmerListingAssistantPanel.jsx'),
  'utf8'
);
const intelligenceHubSource = fs.readFileSync(
  path.resolve('src/pages/FarmerIntelligencePage.jsx'),
  'utf8'
);
const appSource = fs.readFileSync(path.resolve('src/App.jsx'), 'utf8');
const navbarSource = fs.readFileSync(path.resolve('src/components/Navbar.jsx'), 'utf8');
const dashboardSource = fs.readFileSync(
  path.resolve('src/pages/FarmerDashboardPage.jsx'),
  'utf8'
);
const productsPageSource = fs.readFileSync(
  path.resolve('src/pages/FarmerProductsPage.jsx'),
  'utf8'
);
const ordersPageSource = fs.readFileSync(
  path.resolve('src/pages/FarmerOrdersPage.jsx'),
  'utf8'
);
const cssSource = fs.readFileSync(
  path.resolve('src/styles/components.css'),
  'utf8'
);

test('farmerIntelligence helpers filter active sales days and compute peak revenue safely', () => {
  assert.deepEqual(getActiveTrendPoints(null), []);
  assert.equal(computeMaxTrendRevenue([]), 0);

  const sampleTrends = [
    { date: '2026-12-28', orderCount: 0, verifiedPaidRevenue: 0, pendingSettlementRevenue: 0 },
    { date: '2026-12-29', orderCount: 2, verifiedPaidRevenue: 250, pendingSettlementRevenue: 90 },
  ];
  const active = getActiveTrendPoints(sampleTrends);
  assert.equal(active.length, 1);
  assert.equal(active[0].date, '2026-12-29');
  assert.equal(computeMaxTrendRevenue(sampleTrends), 340);
});

test('FarmerDashboardPage embeds FarmerIntelligenceSection with real metrics, empty states, and responsive CSS', () => {
  assert.match(dashboardSource, /getFarmerIntelligenceOverview/);
  assert.match(dashboardSource, /<FarmerIntelligenceSection/);

  for (const label of [
    'Total Products Listed',
    'Available Inventory',
    'Low-Stock Products',
    'Out-of-Stock Products',
    'Total Farm Orders',
    'Verified Completed Revenue',
    'Best-Performing Products',
    'Recent Sales Trends',
  ]) {
    assert.ok(sectionSource.includes(label), `Expected FarmerIntelligenceSection to include "${label}"`);
  }

  assert.match(sectionSource, /No product sales recorded yet/);
  assert.match(sectionSource, /No non-cancelled orders in the last 14 days/);
  assert.match(cssSource, /\.intelligence-trend-bars/);
  assert.match(cssSource, /@media \(max-width: 959px\)[\s\S]*\.intelligence-split-grid/);
});

test('smart inventory helpers distinguish estimated suggestions from manual restocks and enforce approval flow', () => {
  assert.equal(getHealthBadgeClass('OUT_OF_STOCK'), 'badge-red');
  assert.equal(getHealthBadgeClass('LOW_STOCK'), 'badge-orange');
  assert.equal(getHealthBadgeClass('EXPIRING_SOON'), 'badge-orange');
  assert.equal(getHealthBadgeClass('WATCH'), 'badge-blue');
  assert.equal(getHealthBadgeClass('HEALTHY'), 'badge-green');

  const estimatedDraft = buildRestockDraft(
    {
      productId: 'prod-1',
      productName: 'Organic Millet',
      sufficientDemandData: true,
      suggestedRestockQuantity: 18,
    },
    30
  );
  assert.equal(estimatedDraft.productId, 'prod-1');
  assert.equal(estimatedDraft.type, 'RESTOCK');
  assert.equal(estimatedDraft.quantityChange, '18');
  assert.equal(estimatedDraft.isEstimatedSuggestion, true);

  const insufficientDraft = buildRestockDraft(
    {
      productId: 'prod-2',
      productName: 'Pending Barley',
      sufficientDemandData: false,
      suggestedRestockQuantity: null,
    },
    30
  );
  assert.equal(insufficientDraft.isEstimatedSuggestion, false);
  assert.equal(insufficientDraft.quantityChange, '10');

  assert.match(inventorySectionSource, /Smart Inventory Assistant/);
  assert.match(inventorySectionSource, /Actual Stock/);
  assert.match(inventorySectionSource, /ESTIMATED/);
  assert.match(inventorySectionSource, /Show restock required only/);
  assert.match(productsPageSource, /getFarmerInventoryInsights/);
  assert.match(productsPageSource, /Farmer Approval Required:/);
  assert.match(productsPageSource, /Approve &amp; Apply Stock Update/);
});

test('sales analytics helpers and UI support daily/weekly/monthly tabs and exclude unpaid orders', () => {
  assert.equal(getPerformanceTierBadgeClass('TOP_PERFORMER'), 'badge-green');
  assert.equal(getPerformanceTierBadgeClass('STEADY'), 'badge-blue');
  assert.equal(getPerformanceTierBadgeClass('SLOW_MOVING'), 'badge-orange');
  assert.equal(getPerformanceTierBadgeClass('NO_ORDERS'), 'badge-red');

  assert.equal(getTrendDirectionBadgeClass('UP'), 'badge-green');
  assert.equal(getTrendDirectionBadgeClass('DOWN'), 'badge-red');
  assert.equal(getTrendDirectionBadgeClass('STEADY'), 'badge-blue');
  assert.equal(getTrendDirectionBadgeClass('INSUFFICIENT_DATA'), 'badge-neutral');

  assert.match(salesSectionSource, /Daily \(14d\)/);
  assert.match(salesSectionSource, /Weekly \(8w\)/);
  assert.match(salesSectionSource, /Monthly \(6m\)/);
  assert.match(salesSectionSource, /Best-Selling/);
  assert.match(salesSectionSource, /Slow-Moving/);
  assert.match(salesSectionSource, /Excluded Cancelled \/ Failed/);
  assert.match(ordersPageSource, /getFarmerSalesAnalytics/);
  assert.match(ordersPageSource, /<FarmerSalesInsightsSection/);
});

test('FarmerAssistantPanel exposes quick advisory questions and connects cleanly to FarmerDashboardPage', () => {
  assert.equal(typeof askFarmerAssistant, 'function');
  assert.equal(FARMER_ASSISTANT_PROMPTS.length, 7);
  assert.match(assistantPanelSource, /Advisory Only/);
  assert.match(assistantPanelSource, /Ask Farm Assistant/);
  assert.match(assistantPanelSource, /Meko Context Linked/);
  assert.match(dashboardSource, /<FarmerAssistantPanel/);
});

test('FarmerListingAssistantPanel enforces review-before-saving and integrates into FarmerProductsPage', () => {
  assert.equal(typeof analyzeProductListing, 'function');
  assert.equal(getListingQualityBadgeClass('PASS'), 'badge-green');
  assert.equal(getListingQualityBadgeClass('IMPROVE'), 'badge-orange');
  assert.equal(getListingQualityBadgeClass('WARN'), 'badge-red');

  assert.match(listingAssistantPanelSource, /Product Listing Assistant/);
  assert.match(listingAssistantPanelSource, /Apply Title &amp; Description to Form/);
  assert.match(listingAssistantPanelSource, /No unverified certifications, origin, or nutrition claims are added/);
  assert.match(productsPageSource, /Listing Assistant Check/);
  assert.match(productsPageSource, /<FarmerListingAssistantPanel/);
});

test('FarmerIntelligencePage integrates unified Intelligence hub into App routing and Farmer Navbar', () => {
  assert.match(appSource, /\/farmer\/intelligence/);
  assert.match(appSource, /FarmerIntelligencePage/);
  assert.match(navbarSource, /\/farmer\/intelligence/);
  assert.match(intelligenceHubSource, /role="tablist"/);
  assert.match(intelligenceHubSource, /<FarmerIntelligenceSection/);
  assert.match(intelligenceHubSource, /<FarmerInventoryAssistantSection/);
  assert.match(intelligenceHubSource, /<FarmerSalesInsightsSection/);
  assert.match(intelligenceHubSource, /<FarmerAssistantPanel/);
  assert.match(productsPageSource, /restockDraft/);
});
