import { Outlet } from 'react-router-dom';
import Navbar from './Navbar';

export default function Layout() {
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
        <div className="container" style={{ display: 'flex', justifyContent: 'space-between', flexWrap: 'wrap', gap: '0.75rem' }}>
          <span>AgriConnect — From Farmers to Your Doorstep</span>
          <span>Direct farm-to-consumer agricultural marketplace</span>
        </div>
      </footer>
    </>
  );
}
