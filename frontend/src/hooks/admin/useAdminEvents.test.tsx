import { describe, expect, it, vi, beforeEach } from 'vitest';
import { renderHook, waitFor } from '@testing-library/react';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import type { ReactNode } from 'react';
import { adminApi } from '@/lib/adminApi';
import { useCopyMeeting } from './useAdminEvents';

vi.mock('@/lib/adminApi', () => ({
  adminApi: {
    getEvent: vi.fn(), createEvent: vi.fn(), addEventClass: vi.fn(), listEvents: vi.fn(),
    dayPlan: { get: vi.fn(), save: vi.fn() },
    formats: { list: vi.fn() },
  },
}));

const wrapper = ({ children }: { children: ReactNode }) => (
  <QueryClientProvider client={new QueryClient()}>{children}</QueryClientProvider>
);

const request = { name: 'Spring', eventDate: '2026-12-12', trackId: null, sourceEventId: 1 };

describe('useCopyMeeting', () => {
  beforeEach(() => {
    vi.resetAllMocks();
    vi.mocked(adminApi.getEvent).mockResolvedValue({
      id: 1, eventDate: '2026-12-05', trackId: 4,
      classes: [{ id: 10, racingClassId: 2, templateId: 6 }, { id: 11, racingClassId: 3, templateId: null }],
    } as never);
    vi.mocked(adminApi.dayPlan.get).mockResolvedValue({
      eventId: 1, problems: [], classFormats: { 10: { type: 'TIMED' }, 11: { type: 'TIMED' } },
      days: [{ planDate: '2026-12-05', startMinute: 540, spans: [] }],
    } as never);
    vi.mocked(adminApi.formats.list).mockResolvedValue([{ id: 9 }] as never);
    vi.mocked(adminApi.createEvent).mockResolvedValue({ id: 50 } as never);
    vi.mocked(adminApi.addEventClass).mockImplementation(async (_event, body) => ({ id: body.racingClassId + 100 }) as never);
    vi.mocked(adminApi.dayPlan.save).mockResolvedValue({} as never);
  });

  it('copies the track, every class and the plan with formats keyed by the new classes', async () => {
    const { result } = renderHook(() => useCopyMeeting(), { wrapper });
    result.current.mutate(request);
    await waitFor(() => expect(result.current.isSuccess).toBe(true));

    expect(adminApi.createEvent).toHaveBeenCalledWith({ name: 'Spring', eventDate: '2026-12-12', trackId: 4 });
    expect(adminApi.addEventClass).toHaveBeenCalledWith(50, { racingClassId: 2, templateId: 6 });
    // A class whose format came from the planner has no template, so it takes the first one
    expect(adminApi.addEventClass).toHaveBeenCalledWith(50, { racingClassId: 3, templateId: 9 });
    const [eventId, days, formats] = vi.mocked(adminApi.dayPlan.save).mock.calls[0];
    expect(eventId).toBe(50);
    expect(days[0].planDate).toBe('2026-12-12');
    expect(Object.keys(formats).sort()).toEqual(['102', '103']);
    expect(result.current.data).toEqual({ eventId: 50, skippedClasses: 0, planSaved: true });
  });

  it('counts a class that cannot be added and carries on', async () => {
    vi.mocked(adminApi.addEventClass).mockRejectedValueOnce(new Error('no')).mockResolvedValueOnce({ id: 103 } as never);
    const { result } = renderHook(() => useCopyMeeting(), { wrapper });
    result.current.mutate(request);
    await waitFor(() => expect(result.current.isSuccess).toBe(true));

    expect(result.current.data).toMatchObject({ skippedClasses: 1, planSaved: true });
  });

  it('reports a plan that cannot be saved without failing the copy', async () => {
    vi.mocked(adminApi.dayPlan.save).mockRejectedValue(new Error('400'));
    const { result } = renderHook(() => useCopyMeeting(), { wrapper });
    result.current.mutate(request);
    await waitFor(() => expect(result.current.isSuccess).toBe(true));

    expect(result.current.data).toMatchObject({ eventId: 50, planSaved: false });
  });
});
