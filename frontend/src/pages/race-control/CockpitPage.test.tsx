import { describe, it, expect, vi, beforeEach } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { toast } from 'sonner';
import CockpitPage from './CockpitPage';

const mockUser = vi.fn();
vi.mock('@/hooks/useAuth', () => ({ useAuth: () => ({ user: mockUser() }) }));
vi.mock('@/context/HelpContext', () => ({ useHelpContent: vi.fn() }));

const mockRunOrder = vi.fn();
vi.mock('@/hooks/race-control/useRunOrder', () => ({ useRunOrder: () => mockRunOrder() }));
const mockMutate = vi.fn();
vi.mock('@/hooks/race-control/useRaceStateMutations', () => ({
  useRaceStateMutations: () =>
    new Proxy({}, { get: () => ({ mutate: mockMutate, isPending: false }) }),
}));
vi.mock('./panels/LiveTimingPanel', () => ({ LiveTimingPanel: () => <p>live table</p> }));
vi.mock('./panels/FeaturedDriverPanel', () => ({ FeaturedDriverPanel: () => <p>featured driver</p> }));
vi.mock('./panels/DriverVoicePanel', () => ({ DriverVoicePanel: () => <p>driver voice</p> }));
const mockWrongHeat = vi.fn(() => []);
vi.mock('@/hooks/race-control/useWrongHeat', () => ({ useWrongHeat: () => mockWrongHeat() }));
const mockUseStomp = vi.fn<(topic: string | null) => { data: unknown; status: string }>(() => ({ data: null, status: 'connected' }));
vi.mock('@/hooks/race-control/useStomp', () => ({ useStomp: (topic: string | null) => mockUseStomp(topic) }));
vi.mock('@/hooks/race-control/useLiveTiming', () => ({ useLiveTiming: () => ({ rows: [] }) }));
vi.mock('@/hooks/race-control/useAnnouncements', () => ({
  useAnnouncements: () => ({ playBeep: vi.fn(), setClipMap: vi.fn(), markAbandoned: vi.fn(), clearAbandoned: vi.fn() }),
}));
const mockReadiness = vi.fn<() => unknown>(() => undefined);
vi.mock('@/hooks/race-control/usePreRaceReadiness', () => ({ usePreRaceReadiness: () => ({ data: mockReadiness() }) }));
vi.mock('@/hooks/race-control/usePregeneratedClips', () => ({ usePregeneratedClips: () => undefined }));
vi.mock('@/lib/audioApi', () => ({
  getAudioSettings: vi.fn().mockResolvedValue(null),
  voiceOf: () => ({ masterSpeed: 1, speeds: {}, names: {} }),
}));
vi.mock('sonner', () => ({ toast: { success: vi.fn(), error: vi.fn() } }));
vi.mock('./panels/AudioSettingsPanel', () => ({ AudioSettingsPanel: () => null }));

vi.mock('@/lib/adminApi', () => ({
  adminApi: {
    experimental: { get: vi.fn().mockResolvedValue({ features: [] }) },
    getEvent: vi.fn().mockResolvedValue({
      id: 7,
      classes: [{ id: 11, racingClassId: 3, configSnapshot: { type: 'TIMED' } }],
    }),
    listRacingClasses: vi.fn().mockResolvedValue([{ id: 3, name: '13.5 Touring' }]),
    generateRounds: vi.fn().mockResolvedValue(undefined),
    getRoundDefaults: vi.fn().mockResolvedValue({
      practiceRoundsCount: 2, qualifyingRoundsCount: 3, maxCarsPerHeat: 10, minCarsPerHeat: 2,
      classes: [{ eventClassId: 11, finalsCount: 2, staggerIntervalSeconds: 1 }],
    }),
  },
}));

import { adminApi } from '@/lib/adminApi';

function cockpit(qc: QueryClient) {
  return (
    <QueryClientProvider client={qc}>
      <MemoryRouter initialEntries={['/race-control/event/7']}>
        <Routes>
          <Route path="/race-control/event/:eventId" element={<CockpitPage />} />
        </Routes>
      </MemoryRouter>
    </QueryClientProvider>
  );
}

function renderCockpit() {
  const qc = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  const result = render(cockpit(qc));
  return { ...result, rerenderCockpit: () => result.rerender(cockpit(qc)) };
}

describe('CockpitPage with no races', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    mockRunOrder.mockReturnValue({ data: [], isLoading: false, isError: false });
  });

  it('lets a race director generate the rounds', async () => {
    mockUser.mockReturnValue({ roles: ['RACE_DIRECTOR'] });
    renderCockpit();

    expect(screen.getByText('No races yet')).toBeInTheDocument();
    // The button waits until it is known whether the event has a day plan (#1030)
    await waitFor(() => expect(screen.getByRole('button', { name: 'Generate Rounds' })).toBeEnabled());
    fireEvent.click(screen.getByRole('button', { name: 'Generate Rounds' }));

    await screen.findByText('13.5 Touring');
    fireEvent.click(screen.getByRole('button', { name: 'Generate Rounds' }));

    await waitFor(() => expect(adminApi.generateRounds).toHaveBeenCalledTimes(1));
    expect(vi.mocked(adminApi.generateRounds).mock.calls[0][0]).toBe(7);
    expect(vi.mocked(adminApi.generateRounds).mock.calls[0][1].classFinalsConfigs).toEqual([
      expect.objectContaining({ eventClassId: 11 }),
    ]);
  });

  it('tells a referee someone else has to generate them', () => {
    mockUser.mockReturnValue({ roles: ['REFEREE'] });
    renderCockpit();

    expect(screen.getByText(/race director or admin needs to generate/i)).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Generate Rounds' })).not.toBeInTheDocument();
  });

  it('shows a load failure instead of offering to generate rounds', () => {
    mockUser.mockReturnValue({ roles: ['RACE_DIRECTOR'] });
    mockRunOrder.mockReturnValue({ data: undefined, isLoading: false, isError: true });
    renderCockpit();

    expect(screen.getByText(/could not load the run order/i)).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Generate Rounds' })).not.toBeInTheDocument();
  });
});

describe('CockpitPage with the grid called', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    mockUser.mockReturnValue({ roles: ['RACE_DIRECTOR'] });
    mockRunOrder.mockReturnValue({
      data: [{ raceId: 3, status: 'GRID', roundType: 'PRACTICE', roundNumber: 1, className: '13.5 Touring', heatNumber: 1 }],
      isLoading: false,
      isError: false,
    });
  });

  it('says drivers are called by name every interval for a staggered start', () => {
    mockReadiness.mockReturnValue({ startType: 'STAGGER', staggerIntervalSeconds: 4, gridCall: [], marshalDuty: [], marshalsPending: false });
    renderCockpit();
    expect(screen.getByTestId('start-type-note')).toHaveTextContent(/called by name every 4 seconds in grid order/i);
  });

  it('says drivers are not called one by one for a rolling start', () => {
    mockReadiness.mockReturnValue({ startType: 'ROLLING', staggerIntervalSeconds: 4, gridCall: [], marshalDuty: [], marshalsPending: false });
    renderCockpit();
    expect(screen.getByTestId('start-type-note')).toHaveTextContent(/not called one by one/i);
  });
});

describe('CockpitPage with a running race', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    mockReadiness.mockReturnValue(undefined);
    mockRunOrder.mockReturnValue({
      data: [{ raceId: 3, status: 'RUNNING', roundType: 'PRACTICE', roundNumber: 1, className: '13.5 Touring', heatNumber: 1 }],
      isLoading: false,
      isError: false,
    });
  });

  it('offers Finish Race to a race director', () => {
    mockUser.mockReturnValue({ roles: ['RACE_DIRECTOR'] });
    renderCockpit();
    expect(screen.getByRole('button', { name: 'Finish Race' })).toBeInTheDocument();
  });

  it('hides Finish Race from a referee', () => {
    mockUser.mockReturnValue({ roles: ['REFEREE'] });
    renderCockpit();
    expect(screen.queryByRole('button', { name: 'Finish Race' })).not.toBeInTheDocument();
  });
});

describe('CockpitPage unknown transponder boxes', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    mockReadiness.mockReturnValue(undefined);
    mockUser.mockReturnValue({ roles: ['RACE_DIRECTOR'] });
    mockRunOrder.mockReturnValue({
      data: [{ raceId: 3, status: 'RUNNING', roundType: 'PRACTICE', roundNumber: 1, className: '13.5 Touring', heatNumber: 1 }],
      isLoading: false,
      isError: false,
    });
  });

  it('shows how often a number was seen and flashes the box on each crossing', () => {
    // One object per crossing, so the page sees a new message only when a new crossing arrives
    const crossings = [1, 2].map((passings) => ({
      data: { transponderNumber: '5595666', passings, seenAtMs: 1_700_000_000_000 + passings },
      status: 'connected',
    }));
    const sighting = (passings: number) => crossings[passings - 1];
    mockUseStomp.mockImplementation((topic) =>
      topic?.endsWith('/unknown-transponder') ? sighting(1) : { data: null, status: 'connected' });
    const { rerenderCockpit } = renderCockpit();

    expect(screen.getByText('5595666')).toBeInTheDocument();
    expect(screen.getByText(/seen 1 time\b/)).toBeInTheDocument();
    const firstFlash = document.querySelector('.unknown-flash');
    expect(firstFlash).not.toBeNull();

    mockUseStomp.mockImplementation((topic) =>
      topic?.endsWith('/unknown-transponder') ? sighting(2) : { data: null, status: 'connected' });
    rerenderCockpit();
    expect(screen.getByText(/seen 2 times/)).toBeInTheDocument();
    // The flash is replayed by a new element, not by the old one
    expect(document.querySelector('.unknown-flash')).not.toBe(firstFlash);
    mockUseStomp.mockImplementation(() => ({ data: null, status: 'connected' }));
  });
});

describe('CockpitPage jump to a race', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    mockUser.mockReturnValue({ roles: ['RACE_DIRECTOR'] });
    mockRunOrder.mockReturnValue({
      data: [
        { raceId: 3, status: 'RUNNING', roundType: 'PRACTICE', roundNumber: 1, className: '13.5 Touring', heatNumber: 1 },
        { raceId: 4, status: 'PENDING', roundType: 'PRACTICE', roundNumber: 1, className: '13.5 Touring', heatNumber: 2 },
      ],
      isLoading: false,
      isError: false,
    });
  });

  it('shows the reason when the server refuses the jump', () => {
    mockMutate.mockImplementationOnce((_vars, options?: { onError?: (err: unknown) => void }) =>
      options?.onError?.({
        isAxiosError: true,
        response: { status: 409, data: { detail: 'Race 3 is still running' } },
      }),
    );
    renderCockpit();

    fireEvent.click(screen.getByText('Heat 2'));
    fireEvent.click(screen.getByRole('button', { name: 'Jump to this race' }));

    expect(mockMutate).toHaveBeenCalledWith({ sourceRaceId: 3, targetRaceId: 4 }, expect.anything());
    expect(toast.error).toHaveBeenCalledWith('Jump to race failed: Race 3 is still running');
  });
});

describe('CockpitPage final guard', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    mockUser.mockReturnValue({ roles: ['RACE_DIRECTOR'] });
    mockUseStomp.mockImplementation(() => ({ data: null, status: 'connected' }));
  });

  function runOrderWith(qualifierStatus: string) {
    mockRunOrder.mockReturnValue({
      data: [
        { raceId: 4, eventClassId: 7, status: qualifierStatus, roundType: 'QUALIFIER', roundNumber: 1, className: '13.5 Touring', heatNumber: 1 },
        { raceId: 5, eventClassId: 7, status: 'PENDING', roundType: 'FINAL', roundNumber: 1, className: '13.5 Touring', heatNumber: 1 },
      ],
      isLoading: false,
      isError: false,
    });
  }

  it('blocks Call Grid on a final while a qualifying heat is unfinished', () => {
    runOrderWith('PENDING');
    renderCockpit();
    // The run order groups heats under their round; the final is the last row
    fireEvent.click(screen.getAllByRole('button', { name: /13.5 Touring/ }).at(-1)!);
    expect(screen.getByRole('button', { name: 'Call Grid' })).toBeDisabled();
    expect(screen.getByText(/1 qualifying heat for 13.5 Touring still to finish/)).toBeInTheDocument();
  });
});

describe('CockpitPage bump-up alert', () => {
  const bumpUpTopic = '/topic/race/5/bump-up-alert';

  function runOrderWith(status: string, roundType: string) {
    mockRunOrder.mockReturnValue({
      data: [{ raceId: 5, status, roundType, roundNumber: 1, className: '13.5 Touring', heatNumber: 2 }],
      isLoading: false,
      isError: false,
    });
  }

  beforeEach(() => {
    vi.clearAllMocks();
    mockUser.mockReturnValue({ roles: ['RACE_DIRECTOR'] });
    mockUseStomp.mockImplementation(() => ({ data: null, status: 'connected' }));
  });

  it('listens while a final is still running, before the server sends the alert', () => {
    runOrderWith('RUNNING', 'FINAL');
    renderCockpit();
    expect(mockUseStomp).toHaveBeenCalledWith(bumpUpTopic);
  });

  it('does not listen for a race that is not a final', () => {
    runOrderWith('RUNNING', 'QUALIFIER');
    renderCockpit();
    expect(mockUseStomp).not.toHaveBeenCalledWith(bumpUpTopic);
  });

  it('toasts a bump-up once, even when the frame comes back again', async () => {
    runOrderWith('FINISHED', 'FINAL');
    // A fresh object on every render stands in for the frame reappearing when the final is selected again
    mockUseStomp.mockImplementation((topic) => ({
      data: topic === bumpUpTopic ? { finishedRaceId: 5, promotedEntryIds: [21, 22] } : null,
      status: 'connected',
    }));
    const { rerenderCockpit } = renderCockpit();
    await waitFor(() => expect(toast.success).toHaveBeenCalled());
    rerenderCockpit();
    rerenderCockpit();
    expect(toast.success).toHaveBeenCalledTimes(1);
    expect(vi.mocked(toast.success).mock.calls[0][0]).toMatch(/2 driver\(s\) promoted/);
  });
});

describe('CockpitPage race control keys experiment', () => {
  const flags = (...on: string[]) => ({
    features: ['nextHeatButton', 'raceKeys', 'quickFinish', 'wrongHeatBulk', 'pinnedWrongHeat'].map((key) => ({
      key, label: key, description: '', enabled: on.includes(key),
    })),
  });

  beforeEach(() => {
    vi.clearAllMocks();
    mockReadiness.mockReturnValue(undefined);
    mockUser.mockReturnValue({ roles: ['RACE_DIRECTOR'] });
  });

  it('calls the grid of a waiting race on Space when the keys switch is on', async () => {
    vi.mocked(adminApi.experimental.get).mockResolvedValue(flags('raceKeys'));
    mockRunOrder.mockReturnValue({
      data: [{ raceId: 3, status: 'PENDING', roundType: 'PRACTICE', roundNumber: 1, className: '13.5 Touring', heatNumber: 1 }],
      isLoading: false, isError: false,
    });
    renderCockpit();

    await waitFor(() => {
      fireEvent.keyDown(document.body, { key: ' ' });
      expect(mockMutate).toHaveBeenCalled();
    });
  });

  it('ignores Space with the keys switch off', async () => {
    vi.mocked(adminApi.experimental.get).mockResolvedValue(flags());
    mockRunOrder.mockReturnValue({
      data: [{ raceId: 3, status: 'PENDING', roundType: 'PRACTICE', roundNumber: 1, className: '13.5 Touring', heatNumber: 1 }],
      isLoading: false, isError: false,
    });
    renderCockpit();
    await screen.findByRole('button', { name: 'Call Grid' });

    fireEvent.keyDown(document.body, { key: ' ' });

    expect(mockMutate).not.toHaveBeenCalled();
  });

  it('does not act on a waiting race while another race is running', async () => {
    vi.mocked(adminApi.experimental.get).mockResolvedValue(flags('raceKeys'));
    mockRunOrder.mockReturnValue({
      data: [
        { raceId: 3, status: 'RUNNING', roundType: 'PRACTICE', roundNumber: 1, className: '13.5 Touring', heatNumber: 1 },
        { raceId: 4, status: 'PENDING', roundType: 'PRACTICE', roundNumber: 1, className: '13.5 Touring', heatNumber: 2 },
      ],
      isLoading: false, isError: false,
    });
    renderCockpit();
    await screen.findByRole('button', { name: 'Finish Race' });

    fireEvent.keyDown(document.body, { key: 'n' });
    fireEvent.keyDown(document.body, { key: ' ' });

    expect(mockMutate).not.toHaveBeenCalled();
  });
});

describe('CockpitPage pinned wrong-heat alert experiment', () => {
  const flagsWith = (on: boolean) => ({
    features: [{ key: 'pinnedWrongHeat', label: 'p', description: '', enabled: on }],
  });
  const running = {
    data: [{ raceId: 3, status: 'RUNNING', roundType: 'PRACTICE', roundNumber: 1, className: '13.5 Touring', heatNumber: 1 }],
    isLoading: false, isError: false,
  };
  const flag = { transponderNumber: '555', carNumber: 4, driverName: 'Sam', heat: 'Heat 2', passings: 3, status: 'OPEN' };

  beforeEach(() => {
    vi.clearAllMocks();
    mockReadiness.mockReturnValue(undefined);
    mockUser.mockReturnValue({ roles: ['RACE_DIRECTOR'] });
    mockRunOrder.mockReturnValue(running);
    mockWrongHeat.mockReturnValue([flag] as never);
  });

  it('puts the alert above the live table when the switch is on', async () => {
    vi.mocked(adminApi.experimental.get).mockResolvedValue(flagsWith(true));
    renderCockpit();
    await waitFor(() => {
      const alerts = screen.getAllByRole('alert');
      expect(alerts).toHaveLength(1);
      expect(alerts[0].compareDocumentPosition(screen.getByText('live table')))
        .toBe(Node.DOCUMENT_POSITION_FOLLOWING);
    });
  });

  it('keeps the alert below the live table when the switch is off', async () => {
    vi.mocked(adminApi.experimental.get).mockResolvedValue(flagsWith(false));
    renderCockpit();
    await waitFor(() => expect(adminApi.experimental.get).toHaveBeenCalled());
    await waitFor(() => {
      const alerts = screen.getAllByRole('alert');
      expect(alerts).toHaveLength(1);
      expect(alerts[0].compareDocumentPosition(screen.getByText('live table')))
        .toBe(Node.DOCUMENT_POSITION_PRECEDING);
    });
  });
});

describe('CockpitPage wrong-heat list under the results experiment', () => {
  const flagsWith = (on: boolean) => ({
    features: [{ key: 'wrongHeatUnderResults', label: 'u', description: '', enabled: on }],
  });
  const flag = { transponderNumber: '555', carNumber: 4, driverName: 'Sam', heat: 'Heat 2', passings: 3, status: 'OPEN' };

  beforeEach(() => {
    vi.clearAllMocks();
    mockReadiness.mockReturnValue(undefined);
    mockUser.mockReturnValue({ roles: ['RACE_DIRECTOR'] });
    mockRunOrder.mockReturnValue({
      data: [{ raceId: 3, status: 'RUNNING', roundType: 'PRACTICE', roundNumber: 1, className: '13.5 Touring', heatNumber: 1 }],
      isLoading: false, isError: false,
    });
    mockWrongHeat.mockReturnValue([flag] as never);
  });

  it('lists the cars right after the live table, before the other panels, when the switch is on', async () => {
    vi.mocked(adminApi.experimental.get).mockResolvedValue(flagsWith(true));
    renderCockpit();
    await waitFor(() => {
      const alerts = screen.getAllByRole('alert');
      expect(alerts).toHaveLength(1);
      expect(alerts[0].compareDocumentPosition(screen.getByText('live table')))
        .toBe(Node.DOCUMENT_POSITION_PRECEDING);
      expect(alerts[0].compareDocumentPosition(screen.getByText('featured driver')))
        .toBe(Node.DOCUMENT_POSITION_FOLLOWING);
    });
  });

  it('shows one list under the results when the pinned switch is on as well', async () => {
    vi.mocked(adminApi.experimental.get).mockResolvedValue({
      features: ['wrongHeatUnderResults', 'pinnedWrongHeat'].map((key) => ({ key, label: key, description: '', enabled: true })),
    });
    renderCockpit();
    await waitFor(() => {
      const alerts = screen.getAllByRole('alert');
      expect(alerts).toHaveLength(1);
      expect(alerts[0].compareDocumentPosition(screen.getByText('live table')))
        .toBe(Node.DOCUMENT_POSITION_PRECEDING);
    });
  });

  it('keeps the cars below the other panels when the switch is off', async () => {
    vi.mocked(adminApi.experimental.get).mockResolvedValue(flagsWith(false));
    renderCockpit();
    await waitFor(() => expect(adminApi.experimental.get).toHaveBeenCalled());
    await waitFor(() => {
      const alerts = screen.getAllByRole('alert');
      expect(alerts[0].compareDocumentPosition(screen.getByText('driver voice')))
        .toBe(Node.DOCUMENT_POSITION_PRECEDING);
    });
  });
});
