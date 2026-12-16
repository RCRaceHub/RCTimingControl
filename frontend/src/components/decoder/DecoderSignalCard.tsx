import { useState } from 'react';
import { Card, CardContent, CardHeader, CardTitle } from '@/components/ui/card';
import { useStomp } from '@/hooks/race-control/useStomp';
import { cn } from '@/lib/utils';
import { merQuality } from './signalQuality';

export interface DecoderSignalDto {
  health: {
    noiseDbfs: number;
    dcOffset: number;
    framesReceived: number;
    framesProcessed: number;
    jitterP95Ms: number;
  } | null;
  passing: {
    transponderNumber: string;
    rssiDb: number;
    merDb: number;
    hitCount: number;
    passDurationUs: number;
  } | null;
}

/**
 * Keeps the latest health and the latest passing across messages that each carry only one; a message with neither
 * clears both. Adjusts state while rendering, as the status bar does, not in an effect.
 */
function useSeen(data: DecoderSignalDto | null | undefined): Pick<DecoderSignalDto, 'health' | 'passing'> {
  const [last, setLast] = useState<DecoderSignalDto | null | undefined>(undefined);
  const [kept, setKept] = useState<Pick<DecoderSignalDto, 'health' | 'passing'>>({ health: null, passing: null });
  if (data !== last) {
    setLast(data);
    if (data) {
      setKept(
        !data.health && !data.passing
          ? { health: null, passing: null }
          : { health: data.health ?? kept.health, passing: data.passing ?? kept.passing },
      );
    }
  }
  return kept;
}

function Row({ label, value, tone }: { label: string; value: string; tone?: string }) {
  return (
    <div className="flex justify-between gap-4 text-sm">
      <dt className="text-muted-foreground">{label}</dt>
      <dd className={cn('font-medium tabular-nums', tone)}>{value}</dd>
    </div>
  );
}

/**
 * What an OpenStint decoder says about how well it hears: its own health (noise, dropped frames, jitter) and how well
 * the last car was heard. Only an OpenStint decoder sends these, so for an RC-4 club the card never appears. Officials
 * only, as the topic is; it changes no time.
 */
export function DecoderSignalCard() {
  const { data } = useStomp<DecoderSignalDto>('/topic/system/decoder-signal');
  // Health and passing arrive as separate messages; each is kept until a clear message says to forget it
  const seen = useSeen(data);
  if (!seen.health && !seen.passing) return null;
  const { health, passing } = seen;
  const received = health?.framesReceived ?? 0;
  const decodedShare = health && received > 0 ? Math.round((health.framesProcessed / received) * 100) : null;

  return (
    <Card className="max-w-xl mt-6">
      <CardHeader>
        <CardTitle className="text-base">Signal (OpenStint)</CardTitle>
      </CardHeader>
      <CardContent className="space-y-4">
        {health && (
          <dl className="space-y-1" aria-label="Decoder health">
            <Row label="Noise" value={`${health.noiseDbfs.toFixed(1)} dBFS`} />
            <Row
              label="DC offset"
              value={health.dcOffset.toFixed(1)}
              tone={health.dcOffset > 10 ? 'text-warning' : undefined}
            />
            <Row label="Frames decoded" value={decodedShare === null ? 'none heard' : `${decodedShare}%`} />
            <Row label="Timing jitter (95%)" value={`${health.jitterP95Ms.toFixed(1)} ms`} />
          </dl>
        )}
        {passing && (
          <dl className="space-y-1" aria-label="Last passing">
            <Row label={`Last car (${passing.transponderNumber}) strength`} value={`${passing.rssiDb.toFixed(1)} dB`} />
            <Row
              label="Signal quality"
              value={`${merQuality(passing.merDb).label} (${passing.merDb.toFixed(1)} dB)`}
              tone={merQuality(passing.merDb).tone}
            />
            <Row label="Hits" value={String(passing.hitCount)} />
          </dl>
        )}
        <p className="text-xs text-muted-foreground">
          Quality below 3 dB: improve the loop, gain or transponder position. Strength near -3 dB is full scale; higher
          means clipping, so lower the gain.
        </p>
      </CardContent>
    </Card>
  );
}
