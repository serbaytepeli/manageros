import { render } from '@testing-library/react-native';

import '../i18n';
import TabsLayout from '../app/(app)/(tabs)/_layout';

type ScreenProps = { name: string; listeners?: { tabPress?: (e: { preventDefault: () => void }) => void } };
const mockScreens: ScreenProps[] = [];

jest.mock('expo-router', () => ({ router: { navigate: jest.fn() } }));
jest.mock('expo-router/js-tabs', () => {
  function Tabs({ children }: { children: unknown }) {
    return children;
  }
  Tabs.Screen = function Screen(props: ScreenProps) {
    mockScreens.push(props);
    return null;
  };
  return { Tabs };
});

const { router } = jest.requireMock('expo-router');

describe('Tab bar', () => {
  beforeEach(() => {
    mockScreens.length = 0;
    jest.clearAllMocks();
  });

  it('opens Takip on "Tümü" from the tab bar, whatever filter was used before', async () => {
    await render(<TabsLayout />);
    const followUps = mockScreens.find((s) => s.name === 'follow-ups');
    const preventDefault = jest.fn();
    followUps!.listeners!.tabPress!({ preventDefault });
    expect(preventDefault).toHaveBeenCalled();
    expect(router.navigate).toHaveBeenCalledWith({ pathname: '/follow-ups', params: { view: 'ALL', at: expect.any(String) } });
  });

  it('leaves the other tabs alone', async () => {
    await render(<TabsLayout />);
    for (const s of mockScreens.filter((x) => x.name !== 'follow-ups')) {
      expect(s.listeners).toBeUndefined();
    }
  });
});
