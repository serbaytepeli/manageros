import { fireEvent, render, screen, waitFor } from '@testing-library/react-native';

import '../i18n';
import LoginScreen from '../app/(auth)/login';
import { signIn } from '../auth/actions';
import { ApiError } from '../api/errors';

jest.mock('expo-router', () => ({
  Link: ({ children }: { children: React.ReactNode }) => children,
}));
jest.mock('../auth/actions', () => ({ signIn: jest.fn() }));

const mockedSignIn = signIn as jest.MockedFunction<typeof signIn>;

describe('LoginScreen', () => {
  beforeEach(() => mockedSignIn.mockReset());

  it('shows validation errors in Turkish and does not call the API', async () => {
    await render(<LoginScreen />);
    await fireEvent.press(screen.getByTestId('login-submit'));
    expect(await screen.findByText('Geçerli bir e-posta girin.')).toBeTruthy();
    expect(screen.getByText('Zorunlu alan')).toBeTruthy();
    expect(mockedSignIn).not.toHaveBeenCalled();
  });

  it('signs in with trimmed credentials', async () => {
    mockedSignIn.mockResolvedValue();
    await render(<LoginScreen />);
    await fireEvent.changeText(screen.getByTestId('login-email'), 'demo@manageros.local');
    await fireEvent.changeText(screen.getByTestId('login-password'), 'Demo-Password-123');
    await fireEvent.press(screen.getByTestId('login-submit'));
    await waitFor(() => expect(mockedSignIn).toHaveBeenCalledWith('demo@manageros.local', 'Demo-Password-123'));
  });

  it('renders server errors by code', async () => {
    mockedSignIn.mockRejectedValue(new ApiError(401, { code: 'invalid-credentials' }));
    await render(<LoginScreen />);
    await fireEvent.changeText(screen.getByTestId('login-email'), 'demo@manageros.local');
    await fireEvent.changeText(screen.getByTestId('login-password'), 'wrong-password');
    await fireEvent.press(screen.getByTestId('login-submit'));
    expect(await screen.findByText('E-posta veya parola hatalı.')).toBeTruthy();
  });

  it('warns when the API URL is a loopback address', async () => {
    await render(<LoginScreen />);
    expect(screen.getByText(/Fiziksel iPhone/)).toBeTruthy();
  });
});
