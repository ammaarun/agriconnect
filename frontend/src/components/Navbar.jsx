import { useEffect, useRef, useState } from 'react';
import { Link, NavLink, useNavigate } from 'react-router-dom';
import { useAuth } from '../context/AuthContext';
import { useCart } from '../context/CartContext';

const SUPPORTS_POPOVER = typeof HTMLElement !== 'undefined' && Object.hasOwn(HTMLElement.prototype, 'popover');

export default function Navbar() {
  const { user, isAuthenticated, logout } = useAuth();
  const { cart, wishlist, unreadNotifications } = useCart();
  const navigate = useNavigate();

  const [menuOpen, setMenuOpen] = useState(false);
  const popoverRef = useRef(null);

  useEffect(() => {
    if (SUPPORTS_POPOVER && popoverRef.current) {
      popoverRef.current.setAttribute('popover', 'auto');
    }
  }, []);

  const closeMenu = () => {
    setMenuOpen(false);
    if (SUPPORTS_POPOVER && popoverRef.current && popoverRef.current.matches(':popover-open')) {
      popoverRef.current.hidePopover();
    }
  };

  const toggleMenu = () => {
    if (SUPPORTS_POPOVER && popoverRef.current) {
      popoverRef.current.togglePopover();
    } else {
      setMenuOpen((prev) => !prev);
    }
  };

  const handleLogout = () => {
    closeMenu();
    logout();
    navigate('/login');
  };

  const renderLinks = (onClick) => (
    <>
      <NavLink to="/" end className="nav-link" onClick={onClick}>
        Marketplace
      </NavLink>

      {!isAuthenticated && (
        <>
          <NavLink to="/login" className="nav-link" onClick={onClick}>
            Sign In
          </NavLink>
          <NavLink to="/register" className="nav-link" onClick={onClick}>
            Register
          </NavLink>
        </>
      )}

      {isAuthenticated && user?.role === 'CONSUMER' && (
        <>
          <NavLink to="/consumer/dashboard" className="nav-link" onClick={onClick}>
            Dashboard
          </NavLink>
          <NavLink to="/consumer/cart" className="nav-link" onClick={onClick}>
            Cart {cart.itemCount > 0 && <span className="nav-badge">{cart.itemCount}</span>}
          </NavLink>
          <NavLink to="/consumer/wishlist" className="nav-link" onClick={onClick}>
            Wishlist {wishlist.itemCount > 0 && <span className="nav-badge">{wishlist.itemCount}</span>}
          </NavLink>
          <NavLink to="/consumer/orders" className="nav-link" onClick={onClick}>
            Orders
          </NavLink>
          <NavLink to="/consumer/assistant" className="nav-link" onClick={onClick}>
            Assistant
          </NavLink>
          <NavLink to="/consumer/profile" className="nav-link" onClick={onClick}>
            Profile
          </NavLink>
        </>
      )}

      {isAuthenticated && user?.role === 'FARMER' && (
        <>
          <NavLink to="/farmer/dashboard" className="nav-link" onClick={onClick}>
            Farm Dashboard
          </NavLink>
          <NavLink to="/farmer/intelligence" className="nav-link" onClick={onClick}>
            Intelligence
          </NavLink>
          <NavLink to="/farmer/products" className="nav-link" onClick={onClick}>
            My Products
          </NavLink>
          <NavLink to="/farmer/orders" className="nav-link" onClick={onClick}>
            Farm Orders
          </NavLink>
          <NavLink to="/farmer/marketing" className="nav-link" onClick={onClick}>
            Marketing AI
          </NavLink>
          <NavLink to="/farmer/profile" className="nav-link" onClick={onClick}>
            Farm Profile
          </NavLink>
        </>
      )}

      {isAuthenticated && user?.role === 'ADMIN' && (
        <>
          <NavLink to="/admin/dashboard" className="nav-link" onClick={onClick}>
            Admin Dashboard
          </NavLink>
          <NavLink to="/admin/approvals" className="nav-link" onClick={onClick}>
            Approvals
          </NavLink>
          <NavLink to="/admin/categories" className="nav-link" onClick={onClick}>
            Categories
          </NavLink>
          <NavLink to="/admin/monitoring" className="nav-link" onClick={onClick}>
            Monitoring
          </NavLink>
        </>
      )}

      {isAuthenticated && (
        <NavLink to="/notifications" className="nav-link" onClick={onClick}>
          Alerts {unreadNotifications > 0 && <span className="nav-badge">{unreadNotifications}</span>}
        </NavLink>
      )}
    </>
  );

  return (
    <header className="site-header">
      <div className="container header-inner">
        <Link to="/" className="brand-link">
          <span className="brand-mark" aria-hidden="true">AC</span>
          <span className="brand-text-wrap">
            AgriConnect
            <span className="brand-subtitle">From Farmers to Your Doorstep</span>
          </span>
        </Link>

        <nav className="nav-desktop" aria-label="Main navigation">
          {renderLinks(undefined)}
        </nav>

        <div className="nav-actions">
          {isAuthenticated && (
            <button type="button" className="btn btn-outline btn-sm" onClick={handleLogout}>
              Sign Out
            </button>
          )}
          <button
            type="button"
            className="btn btn-ghost btn-sm mobile-menu-btn"
            aria-label="Open navigation menu"
            aria-expanded={!SUPPORTS_POPOVER ? menuOpen : undefined}
            onClick={toggleMenu}
          >
            Menu
          </button>
        </div>
      </div>

      {SUPPORTS_POPOVER ? (
        <div ref={popoverRef} className="mobile-nav-popover" aria-label="Mobile menu">
          <div className="form-stack" style={{ gap: '0.35rem' }}>
            {renderLinks(closeMenu)}
            {isAuthenticated && (
              <button type="button" className="btn btn-outline btn-sm" onClick={handleLogout}>
                Sign Out
              </button>
            )}
          </div>
        </div>
      ) : (
        <div className={`container mobile-nav-panel ${menuOpen ? 'open' : ''}`}>
          {renderLinks(closeMenu)}
        </div>
      )}
    </header>
  );
}
