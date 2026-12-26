import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen } from '@testing-library/react-native';

import i18n from '../i18n';
import ObservationEditScreen from '../app/(app)/observations/edit';
import type { Competency } from '../api/types';

const mockAhmet = { id: 'm-1', firstName: 'Ahmet', lastName: 'Yılmaz', displayName: null, fullName: 'Ahmet Yılmaz', role: 'SOFTWARE_DEVELOPER' };
const mockAyse = { id: 'm-2', firstName: 'Ayşe', lastName: 'Demir', displayName: null, fullName: 'Ayşe Demir', role: 'BUSINESS_ANALYST' };

/** As the server returns them: built-in entries have a code and no name. */
const competency = (id: string, code: string | null, name: string | null, applicableRole: Competency['applicableRole'] = null): Competency => ({
  id, code, name, applicableRole, archived: false, sortOrder: 0, builtIn: code != null, version: 0,
});
const mockCatalogue = [
  competency('3232af7b-7ca9-4f47-bde7-11cf2131c5e7', 'PROACTIVITY', null),
  competency('6b0d4d4e-1c1b-4c8e-9c51-1f2c3d4e5f60', 'COMMUNICATION', null),
  competency('9f1e2d3c-4b5a-4968-8776-655443322110', 'CODE_QUALITY', null, 'SOFTWARE_DEVELOPER'),
  competency('0a1b2c3d-4e5f-4a6b-8c7d-8e9f0a1b2c3d', 'ANALYSIS_QUALITY', null, 'BUSINESS_ANALYST'),
  competency('11111111-2222-4333-8444-555555555555', null, 'Müşteri odaklılık'),
];

let mockParams: Record<string, string | undefined> = {};
jest.mock('expo-router', () => ({ router: { back: jest.fn() }, useLocalSearchParams: () => mockParams }));
jest.mock('../api/endpoints', () => ({ aiApi: {}, observationApi: { get: jest.fn() } }));
jest.mock('../api/queries', () => ({
  keys: { observation: (id: string) => ['observation', id] },
  useActiveTeam: () => ({ data: [mockAhmet, mockAyse], isPending: false }),
  useCompetencies: () => ({ data: mockCatalogue, isPending: false }),
  invalidateRecords: jest.fn(),
}));

async function renderScreen() {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false, gcTime: Infinity } } });
  await render(<QueryClientProvider client={client}><ObservationEditScreen /></QueryClientProvider>);
}

describe('Observation form competencies', () => {
  afterEach(async () => {
    await i18n.changeLanguage('tr');
  });

  it('shows competency names, never ids, filtered to the member role', async () => {
    mockParams = { memberId: 'm-1' };
    await renderScreen();
    expect(screen.getByText('Proaktiflik')).toBeTruthy();
    expect(screen.getByText('İletişim')).toBeTruthy();
    expect(screen.getByText('Kod kalitesi')).toBeTruthy();
    expect(screen.getByText('Müşteri odaklılık')).toBeTruthy();
    // Analyst-only competency is not offered for a developer.
    expect(screen.queryByText('Analiz kalitesi')).toBeNull();
    expect(screen.queryByText(/[0-9a-f]{8}-[0-9a-f]{4}-/)).toBeNull();
  });

  it('offers analyst competencies for a business analyst', async () => {
    mockParams = { memberId: 'm-2' };
    await renderScreen();
    expect(screen.getByText('Analiz kalitesi')).toBeTruthy();
    expect(screen.queryByText('Kod kalitesi')).toBeNull();
  });

  it('uses English names in English', async () => {
    await i18n.changeLanguage('en');
    mockParams = { memberId: 'm-1' };
    await renderScreen();
    expect(screen.getByText('Proactivity')).toBeTruthy();
    expect(screen.getByText('Code quality')).toBeTruthy();
    expect(screen.queryByText(/[0-9a-f]{8}-[0-9a-f]{4}-/)).toBeNull();
  });
});
