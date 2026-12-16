import { createContext, useCallback, useContext, useEffect, useState } from 'react';
import apiClient from '../api/client';
import { useAuth } from './AuthContext';

const CartContext = createContext(null);

export function CartProvider({ children }) {
  const { user, isAuthenticated } = useAuth();
  const isConsumer = isAuthenticated && user?.role === 'CONSUMER';

  const [cart, setCart] = useState({ items: [], itemCount: 0, subtotal: 0 });
  const [wishlist, setWishlist] = useState({ items: [], itemCount: 0 });
  const [unreadNotifications, setUnreadNotifications] = useState(0);

  const refreshCounts = useCallback(async () => {
    if (!isAuthenticated) {
      setCart({ items: [], itemCount: 0, subtotal: 0 });
      setWishlist({ items: [], itemCount: 0 });
      setUnreadNotifications(0);
      return;
    }

    try {
      const notifRes = await apiClient.get('/notifications/unread-count');
      setUnreadNotifications(notifRes.data?.unreadCount ?? 0);
    } catch {
      // ignore transient unread count failures
    }

    if (isConsumer) {
      try {
        const [cartRes, wishRes] = await Promise.all([
          apiClient.get('/consumer/cart'),
          apiClient.get('/consumer/wishlist'),
        ]);
        setCart(cartRes.data || { items: [], itemCount: 0, subtotal: 0 });
        setWishlist(wishRes.data || { items: [], itemCount: 0 });
      } catch {
        // ignore if blocked or session changed
      }
    } else {
      setCart({ items: [], itemCount: 0, subtotal: 0 });
      setWishlist({ items: [], itemCount: 0 });
    }
  }, [isAuthenticated, isConsumer]);

  useEffect(() => {
    refreshCounts();
  }, [refreshCounts]);

  const addToCart = async (productId, quantity = 1) => {
    const { data } = await apiClient.post('/consumer/cart/items', { productId, quantity });
    setCart(data);
    return data;
  };

  const updateCartItem = async (productId, quantity) => {
    const { data } = await apiClient.put(`/consumer/cart/items/${productId}`, { quantity });
    setCart(data);
    return data;
  };

  const removeCartItem = async (productId) => {
    const { data } = await apiClient.delete(`/consumer/cart/items/${productId}`);
    setCart(data);
    return data;
  };

  const clearCart = async () => {
    const { data } = await apiClient.delete('/consumer/cart');
    setCart(data);
    return data;
  };

  const addToWishlist = async (productId) => {
    const { data } = await apiClient.post('/consumer/wishlist/items', { productId });
    setWishlist(data);
    return data;
  };

  const removeFromWishlist = async (productId) => {
    const { data } = await apiClient.delete(`/consumer/wishlist/items/${productId}`);
    setWishlist(data);
    return data;
  };

  return (
    <CartContext.Provider
      value={{
        cart,
        wishlist,
        unreadNotifications,
        refreshCounts,
        addToCart,
        updateCartItem,
        removeCartItem,
        clearCart,
        addToWishlist,
        removeFromWishlist,
      }}
    >
      {children}
    </CartContext.Provider>
  );
}

export function useCart() {
  const ctx = useContext(CartContext);
  if (!ctx) throw new Error('useCart must be used inside CartProvider');
  return ctx;
}
