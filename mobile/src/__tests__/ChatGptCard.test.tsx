import { QueryClientProvider } from '@tanstack/react-query';
import { act, fireEvent, render, screen, waitFor } from '@testing-library/react-native';
import { Alert, AppState, Linking } from 'react-native';

import '../i18n';
import { aiApi, chatGptApi } from '../api/endpoints';
import { ApiError } from '../api/errors';
import { queryClient } from '../api/queries';
import type { ChatGptStatus } from '../api/types';
import { InlineError } from '../components/ui';
import { ChatGptCard, ChatGptPlanBadge } from '../settings/ChatGptCard';
import { CHATGPT_USAGE_URL } from '../settings/chatgpt';
import { useSession } from '../stores/session';

jest.mock('../api/endpoints', () => ({
  chatGptApi: { status: jest.fn(), connect: jest.fn(), recheck: jest.fn(), models: jest.fn(), selectModel: jest.fn(), disconnect: jest.fn() },
  aiApi: { status: jest.fn() },
}));

const api = chatGptApi as jest.Mocked<typeof chatGptApi>;
const ai = aiApi as jest.Mocked<typeof aiApi>;
const PENDING = { connectUrl: 'http://127.0.0.1:1455/connect/abc', expiresAt: '2026-12-26T10:10:00Z' };
const AT = '2026-12-26T10:00:00Z';

function status(overrides: Partial<ChatGptStatus> = {}): ChatGptStatus {
  return {
    providerActive: true, status: 'NOT_CONNECTED', email: null, model: null, connectedAt: null, lastErrorCode: null,
    lastErrorAt: null, pending: null, lastAttempt: null, inProgress: false, ...overrides,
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

  // Cached queries keep a garbage-collection timer that would hold Jest open after the last test.
  afterEach(() => queryClient.clear());

  it('starts Sign in with ChatGPT and shows the link to open on the Mac', async () => {
    api.status.mockResolvedValueOnce(status());
    await renderCard();
    expect(await screen.findByText('ChatGPT ile devam et')).toBeTruthy();
    expect(screen.getByText(/Ücretli API anahtarı gerekmez/)).toBeTruthy();

    api.connect.mockResolvedValue({ connectUrl: 'http://127.0.0.1:1455/connect/abc', expiresAt: '2026-12-26T10:10:00Z', callbackPort: 1455 });
    api.status.mockResolvedValue(status({ pending: PENDING, inProgress: true }));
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

  it('labels AI composers only while the ChatGPT plan is actually usable', async () => {
    ai.status.mockResolvedValue({ provider: 'chatgpt_subscription' } as Awaited<ReturnType<typeof aiApi.status>>);
    api.status.mockResolvedValue(CONNECTED);
    const shown = await render(<QueryClientProvider client={queryClient}><ChatGptPlanBadge /></QueryClientProvider>);
    expect(await screen.findByTestId('chatgpt-plan-badge')).toHaveTextContent('ChatGPT planı kullanılıyor');
    await shown.unmount();

    queryClient.clear();
    api.status.mockResolvedValue(status({ status: 'NOT_ELIGIBLE', email: 'manager@example.test', lastErrorCode: 'chatgpt-not-eligible' }));
    const failed = await render(<QueryClientProvider client={queryClient}><ChatGptPlanBadge /></QueryClientProvider>);
    expect(await screen.findByTestId('chatgpt-plan-unavailable')).toBeTruthy();
    expect(screen.queryByTestId('chatgpt-plan-badge')).toBeNull();
    await failed.unmount();

    queryClient.clear();
    ai.status.mockResolvedValue({ provider: 'deterministic' } as Awaited<ReturnType<typeof aiApi.status>>);
    await render(<QueryClientProvider client={queryClient}><ChatGptPlanBadge /></QueryClientProvider>);
    await waitFor(() => expect(ai.status).toHaveBeenCalled());
    expect(screen.queryByTestId('chatgpt-plan-badge')).toBeNull();
    expect(api.status).toHaveBeenCalledTimes(2);
  });

  describe('while a sign-in completes', () => {
    beforeEach(() => jest.useFakeTimers());
    afterEach(() => jest.useRealTimers());

    const tick = async () => act(async () => { await jest.advanceTimersByTimeAsync(2100); });

    it('keeps polling through token validation and shows the result by itself', async () => {
      api.status
        .mockResolvedValueOnce(status({ pending: PENDING, inProgress: true, lastAttempt: { outcome: 'PENDING', code: null, at: AT } }))
        // The callback arrived: the link is gone but the tokens are still being validated.
        .mockResolvedValueOnce(status({ inProgress: true, lastAttempt: { outcome: 'COMPLETING', code: null, at: AT } }))
        .mockResolvedValue({ ...CONNECTED, lastAttempt: { outcome: 'CONNECTED', code: null, at: AT } });
      await renderCard();
      expect(await screen.findByTestId('chatgpt-waiting')).toBeTruthy();
      expect(screen.getByTestId('chatgpt-connect-url')).toBeTruthy();

      await tick();
      expect(await screen.findByTestId('chatgpt-completing')).toHaveTextContent(/doğrulanıyor/);
      expect(screen.queryByTestId('chatgpt-connect-url')).toBeNull();
      expect(screen.queryByTestId('chatgpt-attempt-error')).toBeNull();
      expect(screen.queryByTestId('chatgpt-connect')).toBeNull();

      await tick();
      expect(await screen.findByTestId('chatgpt-connected-now')).toHaveTextContent('ChatGPT planınız bağlandı.');
      expect(screen.getByTestId('chatgpt-using-plan')).toBeTruthy();
      expect(screen.queryByTestId('chatgpt-completing')).toBeNull();

      // Finished: polling stops.
      const calls = api.status.mock.calls.length;
      await tick();
      await tick();
      expect(api.status.mock.calls.length).toBe(calls);
    });

    it('shows a failed sign-in automatically and offers to start again', async () => {
      api.status
        .mockResolvedValueOnce(status({ inProgress: true, lastAttempt: { outcome: 'COMPLETING', code: null, at: AT } }))
        .mockResolvedValue(status({ lastAttempt: { outcome: 'FAILED', code: 'chatgpt-invalid-identity', at: AT } }));
      await renderCard();
      expect(await screen.findByTestId('chatgpt-completing')).toBeTruthy();
      await tick();
      expect(await screen.findByTestId('chatgpt-attempt-error')).toHaveTextContent('ChatGPT kimliği doğrulanamadı. Tekrar deneyin.');
      expect(screen.getByTestId('chatgpt-connect')).toBeTruthy();
      expect(screen.queryByTestId('chatgpt-using-plan')).toBeNull();
    });

    it('reports a not-eligible account at the end of the sign-in, never as usable', async () => {
      api.status
        .mockResolvedValueOnce(status({ inProgress: true, lastAttempt: { outcome: 'COMPLETING', code: null, at: AT } }))
        .mockResolvedValue(status({ status: 'NOT_ELIGIBLE', email: 'manager@example.test', lastErrorCode: 'chatgpt-not-eligible',
          lastAttempt: { outcome: 'NOT_ELIGIBLE', code: 'chatgpt-not-eligible', at: AT } }));
      await renderCard();
      await tick();
      expect(await screen.findByTestId('chatgpt-not-eligible')).toHaveTextContent(/kullanamıyor/);
      expect(screen.queryByTestId('chatgpt-using-plan')).toBeNull();
      expect(screen.queryByTestId('chatgpt-connected-now')).toBeNull();
      expect(api.models).not.toHaveBeenCalled();
    });
  });

  it('starts polling right after Continue is tapped', async () => {
    api.status.mockResolvedValueOnce(status());
    await renderCard();
    await screen.findByTestId('chatgpt-connect');
    api.connect.mockResolvedValue({ connectUrl: PENDING.connectUrl, expiresAt: PENDING.expiresAt, callbackPort: 1455 });
    // Even if the next status fetch is slow, the link and the waiting state are shown from the connect response.
    api.status.mockImplementation(() => new Promise(() => undefined));
    await fireEvent.press(screen.getByTestId('chatgpt-connect'));
    expect(await screen.findByTestId('chatgpt-connect-url')).toHaveTextContent(PENDING.connectUrl);
    expect(queryClient.getQueryData<ChatGptStatus>(['chatGpt'])?.inProgress).toBe(true);
  });

  it('checks again when the app returns to the foreground', async () => {
    let onChange: ((state: string) => void) | undefined;
    const original = AppState.addEventListener;
    AppState.addEventListener = ((_type: string, handler: (state: string) => void) => {
      onChange = handler;
      return { remove: jest.fn() };
    }) as unknown as typeof AppState.addEventListener;
    try {
      api.status.mockResolvedValue(status({ pending: PENDING, inProgress: true }));
      const view = await renderCard();
      await screen.findByTestId('chatgpt-waiting');
      const calls = api.status.mock.calls.length;
      api.status.mockResolvedValue({ ...CONNECTED, lastAttempt: { outcome: 'CONNECTED', code: null, at: AT } });
      await act(async () => { onChange?.('active'); });
      await waitFor(() => expect(api.status.mock.calls.length).toBeGreaterThan(calls));
      expect(await screen.findByTestId('chatgpt-using-plan')).toBeTruthy();
      await view.unmount();
    } finally {
      AppState.addEventListener = original;
    }
  });

  it('explains an unverified connection and re-checks it', async () => {
    api.status.mockResolvedValue(status({ status: 'UNVERIFIED', email: 'manager@example.test', lastErrorCode: 'chatgpt-models-unavailable' }));
    await renderCard();
    expect(await screen.findByTestId('chatgpt-unverified')).toBeTruthy();
    expect(screen.getByTestId('chatgpt-last-error')).toHaveTextContent(/modelleri şu anda alınamadı/);
    expect(screen.queryByTestId('chatgpt-using-plan')).toBeNull();
    expect(screen.queryByTestId('chatgpt-connect')).toBeNull();
    expect(api.models).not.toHaveBeenCalled();

    api.recheck.mockResolvedValue(CONNECTED);
    api.status.mockResolvedValue(CONNECTED);
    await fireEvent.press(screen.getByTestId('chatgpt-recheck'));
    await waitFor(() => expect(api.recheck).toHaveBeenCalled());
    expect(await screen.findByTestId('chatgpt-using-plan')).toBeTruthy();
  });

  it('shows why a re-check failed', async () => {
    api.status.mockResolvedValue(status({ status: 'NOT_ELIGIBLE', lastErrorCode: 'chatgpt-not-eligible' }));
    await renderCard();
    await screen.findByTestId('chatgpt-recheck');
    api.recheck.mockRejectedValue(new ApiError(403, { code: 'chatgpt-not-eligible' }));
    await fireEvent.press(screen.getByTestId('chatgpt-recheck'));
    expect(await screen.findByText('Bu ChatGPT hesabı, planını üçüncü taraf uygulamalarda kullanmaya uygun değil.')).toBeTruthy();
  });

  it('switches account without disconnecting the current one first', async () => {
    api.status.mockResolvedValue(CONNECTED);
    await renderCard();
    await screen.findByTestId('chatgpt-other-account');
    alert.mockClear();
    await fireEvent.press(screen.getByTestId('chatgpt-other-account'));
    const [title, body, buttons] = alert.mock.calls[0] as [string, string, { text: string; onPress?: () => void }[]];
    expect(title).toBe('Başka hesap kullan');
    expect(body).toMatch(/mevcut bağlantınız kullanılmaya devam eder/);
    api.connect.mockResolvedValue({ connectUrl: PENDING.connectUrl, expiresAt: PENDING.expiresAt, callbackPort: 1455 });
    api.status.mockResolvedValue({ ...CONNECTED, pending: PENDING, inProgress: true });
    await act(async () => { buttons.find((b) => b.text === 'ChatGPT ile devam et')!.onPress!(); });
    await waitFor(() => expect(api.connect).toHaveBeenCalledWith(true));
    expect(api.disconnect).not.toHaveBeenCalled();
    // The current connection keeps working while the new sign-in is pending.
    expect(await screen.findByTestId('chatgpt-connect-url')).toBeTruthy();
    expect(screen.getByTestId('chatgpt-using-plan')).toBeTruthy();
  });

  it.each([
    ['chatgpt-plan-usage-disabled', /kullanımına izin verilmedi/],
    ['chatgpt-not-eligible', /uygun değil/],
    ['chatgpt-models-unavailable', /modelleri şu anda alınamadı/],
    ['chatgpt-no-model', /kullanılabilir model yok/],
  ])('explains a rejected account switch (%s) and keeps showing the current connection', async (code, reason) => {
    api.status.mockResolvedValue({ ...CONNECTED, lastAttempt: { outcome: 'SWITCH_FAILED', code, at: AT } });
    await renderCard();
    const notice = await screen.findByTestId('chatgpt-switch-failed');
    expect(notice).toHaveTextContent(/Hesap değiştirilemedi; mevcut ChatGPT bağlantınız korunuyor/);
    expect(notice).toHaveTextContent(reason);
    expect(screen.getByTestId('chatgpt-using-plan')).toBeTruthy();
    expect(screen.getByTestId('chatgpt-email')).toHaveTextContent('manager@example.test');
    expect(screen.queryByTestId('chatgpt-connected-now')).toBeNull();
  });
});
