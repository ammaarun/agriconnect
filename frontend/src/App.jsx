import { BrowserRouter, Navigate, Route, Routes } from 'react-router-dom';
import { AuthProvider } from './context/AuthContext';
import { CartProvider } from './context/CartContext';
import Layout from './components/Layout';
import ErrorBoundary from './components/ErrorBoundary';
import ProtectedRoute from './components/ProtectedRoute';

import HomePage from './pages/HomePage';
import ProductDetailPage from './pages/ProductDetailPage';
import LoginPage from './pages/LoginPage';
import RegisterPage from './pages/RegisterPage';
import NotificationsPage from './pages/NotificationsPage';

import ConsumerDashboardPage from './pages/ConsumerDashboardPage';
import CartPage from './pages/CartPage';
import WishlistPage from './pages/WishlistPage';
import CheckoutPage from './pages/CheckoutPage';
import ConsumerOrdersPage from './pages/ConsumerOrdersPage';
import OrderTrackingPage from './pages/OrderTrackingPage';
import ConsumerProfilePage from './pages/ConsumerProfilePage';
import ConsumerAssistantPage from './pages/ConsumerAssistantPage';

import FarmerDashboardPage from './pages/FarmerDashboardPage';
import FarmerIntelligencePage from './pages/FarmerIntelligencePage';
import FarmerProfilePage from './pages/FarmerProfilePage';
import FarmerProductsPage from './pages/FarmerProductsPage';
import FarmerOrdersPage from './pages/FarmerOrdersPage';
import FarmerMarketingPage from './pages/FarmerMarketingPage';

import AdminDashboardPage from './pages/AdminDashboardPage';
import AdminApprovalsPage from './pages/AdminApprovalsPage';
import AdminCategoriesPage from './pages/AdminCategoriesPage';
import AdminMonitoringPage from './pages/AdminMonitoringPage';

export default function App() {
  return (
    <BrowserRouter>
      <AuthProvider>
        <CartProvider>
          <ErrorBoundary>
            <Routes>
            <Route element={<Layout />}>
              <Route path="/" element={<HomePage />} />
              <Route path="/products/:id" element={<ProductDetailPage />} />
              <Route path="/login" element={<LoginPage />} />
              <Route path="/register" element={<RegisterPage />} />

              <Route element={<ProtectedRoute />}>
                <Route path="/notifications" element={<NotificationsPage />} />
              </Route>

              <Route element={<ProtectedRoute allowedRoles={['CONSUMER']} />}>
                <Route path="/consumer/dashboard" element={<ConsumerDashboardPage />} />
                <Route path="/consumer/cart" element={<CartPage />} />
                <Route path="/consumer/wishlist" element={<WishlistPage />} />
                <Route path="/consumer/checkout" element={<CheckoutPage />} />
                <Route path="/consumer/orders" element={<ConsumerOrdersPage />} />
                <Route path="/consumer/orders/:id" element={<OrderTrackingPage />} />
                <Route path="/consumer/assistant" element={<ConsumerAssistantPage />} />
                <Route path="/consumer/profile" element={<ConsumerProfilePage />} />
              </Route>

              <Route element={<ProtectedRoute allowedRoles={['FARMER']} />}>
                <Route path="/farmer/dashboard" element={<FarmerDashboardPage />} />
                <Route path="/farmer/intelligence" element={<FarmerIntelligencePage />} />
                <Route path="/farmer/profile" element={<FarmerProfilePage />} />
                <Route path="/farmer/products" element={<FarmerProductsPage />} />
                <Route path="/farmer/orders" element={<FarmerOrdersPage />} />
                <Route path="/farmer/marketing" element={<FarmerMarketingPage />} />
              </Route>

              <Route element={<ProtectedRoute allowedRoles={['ADMIN']} />}>
                <Route path="/admin/dashboard" element={<AdminDashboardPage />} />
                <Route path="/admin/approvals" element={<AdminApprovalsPage />} />
                <Route path="/admin/categories" element={<AdminCategoriesPage />} />
                <Route path="/admin/monitoring" element={<AdminMonitoringPage />} />
              </Route>

              <Route path="*" element={<Navigate to="/" replace />} />
            </Route>
            </Routes>
          </ErrorBoundary>
        </CartProvider>
      </AuthProvider>
    </BrowserRouter>
  );
}
