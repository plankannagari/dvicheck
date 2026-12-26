import * as Notifications from 'expo-notifications';
import * as Device from 'expo-device';
import Constants from 'expo-constants';
import apiClient from '../api/apiClient';

// Expo push tokens are issued per EAS project. Standalone/EAS builds have no implicit
// project, so getExpoPushTokenAsync() must be given the id explicitly (Day 41).
// Source: app.json -> expo.extra.eas.projectId (written by `eas init`); EAS builds also
// expose it as Constants.easConfig.projectId.
function easProjectId() {
  return Constants?.expoConfig?.extra?.eas?.projectId ?? Constants?.easConfig?.projectId ?? null;
}

export async function registerForPushToken() {
  try {
    // Only works on physical devices
    if (!Device.isDevice) {
      console.log('Push notifications only work on physical devices');
      return;
    }
    const { status: existingStatus } = await Notifications.getPermissionsAsync();
    let finalStatus = existingStatus;
    if (existingStatus !== 'granted') {
      const { status } = await Notifications.requestPermissionsAsync();
      finalStatus = status;
    }
    if (finalStatus !== 'granted') {
      console.log('Push notification permission not granted');
      return;
    }
    const projectId = easProjectId();
    if (!projectId) {
      // Loud in dev, harmless in release: without it no token can be issued at all
      console.warn('Push token not registered: no EAS projectId (run `eas init` to add extra.eas.projectId to app.json)');
      return;
    }
    const tokenData = await Notifications.getExpoPushTokenAsync({ projectId });
    // Send to backend. Never log the token itself.
    await apiClient.post('/users/me/push-token', { token: tokenData.data });
    console.log('Push token registered');
  } catch (err) {
    // Never crash the app over notifications
    console.log('Push token registration failed:', err?.message);
  }
}
