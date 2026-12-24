import axios from 'axios';
import * as SecureStore from 'expo-secure-store';

import { API_BASE_URL } from '../config/env';
import { navigate, navigationRef } from '../navigation/navigationRef';
import useToastStore from '../store/toastStore';
import { track, EVENTS, proGateFeature } from '../analytics/analytics';

const apiClient = axios.create({
  baseURL: API_BASE_URL,
  timeout: 10000,
  headers: {
    'Content-Type': 'application/json',
  },
});

// ---------------------------------------------------------------------------
// Session refresh (Day 40). Access tokens last 1 h; the 30-day refresh token buys a new pair
// via POST /auth/refresh (rotated each time), so an active user never has to redo the SMS.
// One refresh at a time: concurrent 401s all wait on the same promise.
// ---------------------------------------------------------------------------
let refreshPromise = null;
let sessionExpiredHandled = false;

/**
 * Returns a fresh access token, or null when the session is over (no refresh token, or the
 * server rejected it with 401). Throws only on network/server trouble, so callers can tell
 * "signed out" from "offline". Uses plain axios: must not re-enter these interceptors.
 */
export function refreshAccessToken() {
  if (!refreshPromise) {
    refreshPromise = (async () => {
      const refreshToken = await SecureStore.getItemAsync('refresh_token');
      if (!refreshToken) return null;
      try {
        const res = await axios.post(`${API_BASE_URL}/auth/refresh`, { refreshToken }, { timeout: 10000 });
        const { accessToken, refreshToken: rotated } = res.data?.data || {};
        if (!accessToken || !rotated) return null;
        await SecureStore.setItemAsync('access_token', accessToken);
        await SecureStore.setItemAsync('refresh_token', rotated);
        sessionExpiredHandled = false;
        return accessToken;
      } catch (err) {
        if (err.response?.status === 401 || err.response?.status === 400) return null;
        throw err; // offline / 5xx: keep the session, let this request fail normally
      }
    })().finally(() => { refreshPromise = null; });
  }
  return refreshPromise;
}

// Full sign-out when the session can't be renewed: tokens, in-memory stores, analytics
// identity (clearAuth does track(LOGOUT) + reset()), then back to phone entry. Lazy requires:
// authStore -> notifications -> apiClient would otherwise be an import cycle.
async function handleSessionExpired() {
  if (sessionExpiredHandled) return;
  sessionExpiredHandled = true;
  try {
    await require('../store/authStore').default.getState().clearAuth();
    require('../store/profileStore').default.getState().clearProfile();
    require('../store/referralStore').default.getState().reset();
    require('../store/homeStore').default.getState().clearDashboard();
    require('../store/insightsStore').default.getState().clearInsights();
    require('../store/pantryStore').default.getState().clearPantry();
    require('../store/shoppingStore').default.getState().clearActive();
    require('../store/historyStore').default.setState({
      bills: [], activeBill: null, page: 0, hasMore: true, search: '', error: null,
    });
  } catch (e) {
    console.warn('Session expiry cleanup failed', e);
  }
  const route = navigationRef.isReady() ? navigationRef.getCurrentRoute()?.name : null;
  if (navigationRef.isReady() && !['PhoneEntry', 'OTPVerify', 'Splash'].includes(route)) {
    useToastStore.getState().showToast('Your session ended. Please sign in again.', 'info');
    navigationRef.reset({ index: 0, routes: [{ name: 'PhoneEntry' }] });
  }
}

apiClient.interceptors.request.use(async (config) => {
  const token = await SecureStore.getItemAsync('access_token');
  if (token) {
    config.headers.Authorization = `Bearer ${token}`;
  }
  return config;
});

apiClient.interceptors.response.use(
  (response) => response,
  async (error) => {
    // 402 PRO_REQUIRED — a free-plan limit was hit. Say why, then open the paywall,
    // unless the caller opted out, and don't stack a second one.
    // Requests that are background/passive (not triggered by a user tapping an
    // upgrade-gated action — e.g. the offline sync queue, silent refreshes) must set
    // { skipPaywallRedirect: true } so they never pop a screen the user didn't ask for.
    // No early return: falls through so appError is still set and the original error
    // is rejected below — callers can still read error.response.status / appError.code.
    if (error.response?.status === 402 && !error.config?.skipPaywallRedirect) {
      const feature = proGateFeature(error.config?.url);
      track(EVENTS.PRO_GATE_HIT, { feature });
      useToastStore.getState().showToast(
        error.response.data?.message || 'Upgrade to Pro to continue', 'info');
      if (navigationRef.isReady() && navigationRef.getCurrentRoute()?.name !== 'Paywall') {
        navigate('Paywall', { source: feature });
      }
    }

    // 401: try one refresh + retry. Auth endpoints never trigger it (no session to renew).
    const original = error.config;
    if (error.response?.status === 401 && original && !original._retried
        && !String(original.url || '').startsWith('/auth/')) {
      original._retried = true;
      let fresh;
      try {
        fresh = await refreshAccessToken();
      } catch {
        fresh = undefined; // offline / server error: stay signed in, fall through to reject
      }
      if (fresh) {
        original.headers = { ...original.headers, Authorization: `Bearer ${fresh}` };
        return apiClient(original);
      }
      if (fresh === null) {
        await handleSessionExpired();
      }
    }

    if (error.response) {
      error.appError = {
        code: error.response.data?.code || 'UNKNOWN_ERROR',
        message: error.response.data?.message || 'Something went wrong. Please try again.',
        isNetworkError: false,
      };
    } else if (error.request) {
      error.appError = {
        code: 'NETWORK_ERROR',
        message: "Can't reach the server. Check your connection and try again.",
        isNetworkError: true,
      };
    } else {
      error.appError = {
        code: 'CLIENT_ERROR',
        message: 'Something went wrong. Please try again.',
        isNetworkError: false,
      };
    }

    return Promise.reject(error);
  }
);

export default apiClient;
