import { useEffect, useState } from 'react';

function minuteNow(): number {
  const now = new Date();
  return now.getHours() * 60 + now.getMinutes();
}

/** The browser's local clock as minutes after midnight, refreshed every 20 seconds, for comparing with plan times. */
export function useMinuteOfDay(): number {
  const [minute, setMinute] = useState(minuteNow);
  useEffect(() => {
    const id = window.setInterval(() => setMinute(minuteNow()), 20_000);
    return () => window.clearInterval(id);
  }, []);
  return minute;
}
