import { NavLink, Outlet } from 'react-router-dom';
import Navbar from './Navbar';
import { useAuth } from '../context/AuthContext';
import { useCart } from '../context/CartContext';

export default function Layout() {
  const { user, isAuthenticated } = useAuth();
  const { cart, wishlist } = useCart();
  const isConsumer = isAuthenticated && user?.role === 'CONSUMER';

  return (
    <>
      <a className="skip-link" href="#main-content">
        Skip to main content
      </a>
      <Navbar />
      <main id="main-content" className="container page-shell">
        <Outlet />
      </main>
      <footer className="site-footer">
        <div className="container footer-inner">
          <span>AgriConnect — From Farmers to Your Doorstep</span>
          <span>Direct farm-to-consumer agricultural marketplace</span>
        </div>
      </footer>
      {isConsumer && (
        <nav className="mobile-bottom-nav" aria-label="Quick consumer navigation">
          <NavLink to="/" end className="mobile-bottom-link">
            <span>Market</span>
          </NavLink>
          <NavLink to="/consumer/cart" className="mobile-bottom-link">
            <span>
              Cart{cart.itemCount > 0 && <span className="mobile-bottom-badge">{cart.itemCount}</span>}
            </span>
          </NavLink>
          <NavLink to="/consumer/wishlist" className="mobile-bottom-link">
            <span>
              Wishlist{wishlist.itemCount > 0 && <span className="mobile-bottom-badge">{wishlist.itemCount}</span>}
            </span>
          </NavLink>
          <NavLink to="/consumer/orders" className="mobile-bottom-link">
            <span>Orders</span>
          </NavLink>
        </nav>
      )}
    </>
  );
}
