import { QueryClientProvider } from '@tanstack/react-query';
import { fireEvent, render, screen, waitFor } from '@testing-library/react-native';
import { Alert, Linking } from 'react-native';

import '../i18n';
import { chatGptApi } from '../api/endpoints';
import { ApiError } from '../api/errors';
import { queryClient } from '../api/queries';
import type { ChatGptStatus } from '../api/types';
import { InlineError } from '../components/ui';
import { ChatGptCard, ChatGptPlanBadge } from '../settings/ChatGptCard';
import { CHATGPT_USAGE_URL } from '../settings/chatgpt';
import { useSession } from '../stores/session';

jest.mock('../api/endpoints', () => ({
  chatGptApi: { status: jest.fn(), connect: jest.fn(), models: jest.fn(), selectModel: jest.fn(), disconnect: jest.fn() },
}));

const api = chatGptApi as jest.Mocked<typeof chatGptApi>;

function status(overrides: Partial<ChatGptStatus> = {}): ChatGptStatus {
  return {
    providerActive: true, status: 'NOT_CONNECTED', email: null, model: null, connectedAt: null, lastErrorCode: null,
    lastErrorAt: null, pending: null, lastAttempt: null, ...overrides,
  };
}

const CONNECTED = status({ status: 'CONNECTED', email: 'manager@example.test', model: 'gpt-plan-b', connectedAt: '2026-12-26T10:00:00Z' });
const MODELS = { models: [{ slug: 'gpt-plan-b', displayName: 'Plan B' }, { slug: 'gpt-plan-a', displayName: 'Plan A' }], selected: 'gpt-plan-b' };

async function renderCard() {
  return render(<QueryClientProvider client={queryClient}><ChatGptCard /></QueryClientProvider>);
}

describe('ChatGPT plan settings', () => {
  let alert: jest.SpyInstance;
  let openURL: jest.SpyInstance;

  beforeEach(() => {
    jest.clearAllMocks();
    queryClient.clear();
    alert = jest.spyOn(Alert, 'alert').mockImplementation(() => undefined);
    openURL = jest.spyOn(Linking, 'openURL').mockResolvedValue(undefined);
    useSession.setState({ user: { id: `u-${Math.random()}`, email: 'm@example.test', displayName: 'M', createdAt: '2026-01-01T00:00:00Z' } });
    api.models.mockResolvedValue(MODELS);
  });

  it('starts Sign in with ChatGPT and shows the link to open on the Mac', async () => {
    api.status.mockResolvedValueOnce(status());
    await renderCard();
    expect(await screen.findByText('ChatGPT ile devam et')).toBeTruthy();
    expect(screen.getByText(/Ücretli API anahtarı gerekmez/)).toBeTruthy();

    api.connect.mockResolvedValue({ connectUrl: 'http://127.0.0.1:1455/connect/abc', expiresAt: '2026-12-26T10:10:00Z', callbackPort: 1455 });
    api.status.mockResolvedValue(status({ pending: { connectUrl: 'http://127.0.0.1:1455/connect/abc', expiresAt: '2026-12-26T10:10:00Z' } }));
    await fireEvent.press(screen.getByTestId('chatgpt-connect'));
    expect(api.connect).toHaveBeenCalledWith(false);
    expect(await screen.findByTestId('chatgpt-connect-url')).toHaveTextContent('http://127.0.0.1:1455/connect/abc');
    expect(screen.getByTestId('chatgpt-waiting')).toBeTruthy();
    expect(screen.queryByTestId('chatgpt-connect')).toBeNull();
    await fireEvent.press(screen.getByText('Bu cihazda aç (Simülatör/Mac)'));
    expect(openURL).toHaveBeenCalledWith('http://127.0.0.1:1455/connect/abc');
  });

  it('shows account, model and Using ChatGPT plan when connected, and changes the model', async () => {
    api.status.mockResolvedValue(CONNECTED);
    await renderCard();
    expect(await screen.findByTestId('chatgpt-using-plan')).toHaveTextContent('ChatGPT planı kullanılıyor');
    expect(screen.getByTestId('chatgpt-email')).toHaveTextContent('manager@example.test');
    expect(await screen.findByText('Plan A')).toBeTruthy();

    api.selectModel.mockResolvedValue({ ...MODELS, selected: 'gpt-plan-a' });
    await fireEvent.press(screen.getByText('Plan A'));
    await waitFor(() => expect(api.selectModel).toHaveBeenCalledWith('gpt-plan-a'));

    await fireEvent.press(screen.getByTestId('chatgpt-manage-usage'));
    expect(openURL).toHaveBeenCalledWith(CHATGPT_USAGE_URL);
  });

  it('shows the one-time plan notice once per account', async () => {
    api.status.mockResolvedValue(CONNECTED);
    const first = await renderCard();
    await waitFor(() => expect(alert).toHaveBeenCalledWith('ChatGPT planınızı kullanıyorsunuz', expect.any(String), [{ text: 'Anladım' }]));
    alert.mockClear();
    await first.unmount();
    await renderCard();
    await screen.findByTestId('chatgpt-using-plan');
    await new Promise((r) => setTimeout(r, 20));
    expect(alert).not.toHaveBeenCalledWith('ChatGPT planınızı kullanıyorsunuz', expect.anything(), expect.anything());
  });

  it('disconnects after confirmation and explains an unconfirmed revocation', async () => {
    api.status.mockResolvedValue(CONNECTED);
    await renderCard();
    await screen.findByTestId('chatgpt-disconnect');
    alert.mockClear();
    api.disconnect.mockResolvedValue({ revoked: false, hadTokens: true });
    await fireEvent.press(screen.getByTestId('chatgpt-disconnect'));
    const buttons = alert.mock.calls[0][2] as { text: string; onPress?: () => void }[];
    api.status.mockResolvedValue(status());
    buttons.find((b) => b.text === 'Bağlantıyı kes')!.onPress!();
    await waitFor(() => expect(api.disconnect).toHaveBeenCalledWith(false));
    await waitFor(() => expect(alert).toHaveBeenCalledWith('ChatGPT planı', expect.stringContaining('iptal doğrulanamadı'), expect.any(Array)));
    expect(await screen.findByText('ChatGPT ile devam et')).toBeTruthy();
  });

  it('explains a reached usage limit and a required re-authentication', async () => {
    api.status.mockResolvedValue(status({ status: 'REAUTH_REQUIRED', lastErrorCode: 'chatgpt-usage-limit' }));
    await renderCard();
    expect(await screen.findByTestId('chatgpt-last-error')).toHaveTextContent(/kullanım sınırına ulaşıldı/);
    expect(screen.getByText('ChatGPT oturumunuzun yenilenmesi gerekiyor.')).toBeTruthy();
    expect(screen.getByTestId('chatgpt-connect')).toHaveTextContent('ChatGPT ile yeniden bağlan');
  });

  it('reports a cancelled or failed sign-in', async () => {
    api.status.mockResolvedValue(status({ lastAttempt: { outcome: 'DENIED', code: 'chatgpt-access-denied', at: '2026-12-26T10:00:00Z' } }));
    await renderCard();
    expect(await screen.findByTestId('chatgpt-attempt-error')).toHaveTextContent('ChatGPT bağlantısını iptal ettiniz.');
  });

  it('says when the server does not run the ChatGPT plan provider', async () => {
    api.status.mockResolvedValue(status({ providerActive: false }));
    await renderCard();
    expect(await screen.findByTestId('chatgpt-provider-off')).toBeTruthy();
    expect(screen.queryByTestId('chatgpt-connect')).toBeNull();
  });

  it('offers Manage usage wherever a plan usage-limit error is shown', async () => {
    await render(<InlineError error={new ApiError(429, { code: 'chatgpt-usage-limit' })} />);
    expect(screen.getByText(/ChatGPT planınızın kullanım sınırına ulaşıldı/)).toBeTruthy();
    await fireEvent.press(screen.getByTestId('manage-usage'));
    expect(openURL).toHaveBeenCalledWith(CHATGPT_USAGE_URL);
  });

  it('labels AI composers when the ChatGPT plan is used', async () => {
    const shown = await render(<ChatGptPlanBadge active />);
    expect(screen.getByTestId('chatgpt-plan-badge')).toHaveTextContent('ChatGPT planı kullanılıyor');
    await shown.unmount();
    await render(<ChatGptPlanBadge active={false} />);
    expect(screen.queryByTestId('chatgpt-plan-badge')).toBeNull();
  });
});
