import React, { useState } from 'react';
import {
  View, Text, TextInput, TouchableOpacity,
  StyleSheet, KeyboardAvoidingView, Platform,
  Keyboard, ActivityIndicator, StatusBar
} from 'react-native';
import { sendOtp } from '../api/authApi';
import { COLORS } from '../constants';

// US-first (Day 40): fixed +1 country code, exactly 10 national digits. The backend still
// accepts any E.164 number, so a country picker can be added later without server changes.
const COUNTRY_CODE = '+1';
const NATIONAL_DIGITS = 10;

// "5081111111" -> "(508) 111-1111", built up as the user types
function formatUsPhone(digits) {
  if (digits.length <= 3) return digits;
  if (digits.length <= 6) return `(${digits.slice(0, 3)}) ${digits.slice(3)}`;
  return `(${digits.slice(0, 3)}) ${digits.slice(3, 6)}-${digits.slice(6)}`;
}

export default function PhoneEntryScreen({ navigation }) {
  const [digits, setDigits] = useState(''); // national number only, 0-10 digits
  const [isLoading, setIsLoading] = useState(false);
  const [error, setError] = useState('');

  const handleChange = (text) => {
    let next = text.replace(/\D/g, '');
    // Pasted "+1 508 111 1111" / "15081111111": drop the country code
    if (next.length > NATIONAL_DIGITS && next.startsWith('1')) next = next.slice(1);
    // Backspace over "(", ")", " " or "-" leaves the digits unchanged: remove a digit instead
    if (text.length < formatUsPhone(digits).length && next === digits) next = digits.slice(0, -1);
    setDigits(next.slice(0, NATIONAL_DIGITS));
    setError('');
  };

  const isComplete = digits.length === NATIONAL_DIGITS;

  const handleSendOtp = async () => {
    Keyboard.dismiss();
    setError('');

    // US numbers: area code can't start with 0 or 1
    if (!isComplete || !/^[2-9]/.test(digits)) {
      setError('Enter a valid 10-digit mobile number');
      return;
    }
    const cleanPhone = COUNTRY_CODE + digits; // E.164, same format the backend validates

    setIsLoading(true);
    try {
      await sendOtp(cleanPhone);
      navigation.navigate('OTPVerify', { phone: cleanPhone });
    } catch (err) {
      const msg = err.appError?.message || 'Failed to send the code. Try again.';
      setError(msg);
    } finally {
      setIsLoading(false);
    }
  };

  return (
    <KeyboardAvoidingView
      style={styles.container}
      behavior={Platform.OS === 'ios' ? 'padding' : 'height'}
    >
      <StatusBar barStyle="dark-content" backgroundColor={COLORS.bg} />
      <View style={styles.inner}>
        <Text style={styles.logo}>🧾</Text>
        <Text style={styles.heading}>Sign in or sign up</Text>
        <Text style={styles.subtext}>
          Enter your mobile number and we'll text you a code.{'\n'}
          New here? Your account is created automatically.
        </Text>

        <Text style={styles.label}>Mobile number</Text>
        <View style={[styles.inputRow, error ? styles.inputError : null]}>
          <Text style={styles.countryCode}>{COUNTRY_CODE}</Text>
          <TextInput
            style={styles.input}
            value={formatUsPhone(digits)}
            onChangeText={handleChange}
            placeholder="(555) 123-4567"
            placeholderTextColor={COLORS.inkFaint}
            keyboardType="number-pad"
            textContentType="telephoneNumber"
            autoComplete="tel"
            autoFocus
            editable={!isLoading}
            returnKeyType="done"
            onSubmitEditing={isComplete ? handleSendOtp : undefined}
          />
        </View>

        {error ? <Text style={styles.error}>{error}</Text> : null}

        <TouchableOpacity
          style={[styles.button, (isLoading || !isComplete) && styles.buttonDisabled]}
          onPress={handleSendOtp}
          disabled={isLoading || !isComplete}
          activeOpacity={0.8}
        >
          {isLoading ? (
            <ActivityIndicator color="#fff" size="small" />
          ) : (
            <Text style={styles.buttonText}>Continue</Text>
          )}
        </TouchableOpacity>

        <Text style={styles.disclaimer}>
          By continuing you agree to receive SMS messages.
          Standard rates may apply.
        </Text>
      </View>
    </KeyboardAvoidingView>
  );
}

const styles = StyleSheet.create({
  container: { flex: 1, backgroundColor: COLORS.bg },
  inner: {
    flex: 1, padding: 28,
    alignItems: 'center', justifyContent: 'center',
  },
  logo: { fontSize: 48, marginBottom: 24 },
  heading: {
    fontSize: 26, fontWeight: '400',
    color: COLORS.ink, marginBottom: 8,
    letterSpacing: -0.3,
  },
  subtext: {
    fontSize: 13, color: COLORS.inkLight,
    marginBottom: 32, textAlign: 'center',
  },
  label: {
    alignSelf: 'flex-start', fontSize: 12, fontWeight: '600',
    color: COLORS.inkLight, marginBottom: 6,
  },
  inputRow: {
    width: '100%', flexDirection: 'row', alignItems: 'center',
    backgroundColor: COLORS.card,
    borderWidth: 1, borderColor: COLORS.border,
    borderRadius: 12, paddingHorizontal: 16,
    marginBottom: 8,
  },
  countryCode: {
    fontSize: 18, color: COLORS.ink,
    paddingRight: 10, marginRight: 10,
    borderRightWidth: 1, borderRightColor: COLORS.border,
  },
  input: {
    flex: 1, paddingVertical: 16,
    fontSize: 18, color: COLORS.ink,
  },
  inputError: { borderColor: COLORS.red },
  error: {
    color: COLORS.red, fontSize: 12,
    marginBottom: 12, alignSelf: 'flex-start',
  },
  button: {
    width: '100%', backgroundColor: COLORS.accent,
    borderRadius: 16, padding: 16,
    alignItems: 'center', marginTop: 8,
  },
  buttonDisabled: { opacity: 0.6 },
  buttonText: {
    color: '#fff', fontSize: 16,
    fontWeight: '600', letterSpacing: 0.3,
  },
  disclaimer: {
    fontSize: 11, color: COLORS.inkFaint,
    textAlign: 'center', marginTop: 24,
    lineHeight: 16,
  },
});
