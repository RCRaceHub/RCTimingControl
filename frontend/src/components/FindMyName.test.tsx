import { beforeEach, describe, expect, it } from 'vitest';
import { fireEvent, render, screen } from '@testing-library/react';

import { FindMyName } from './FindMyName';
import { nameMatches, useMyName } from '@/hooks/useMyName';

function Probe() {
  const { matches } = useMyName();
  return <p>{matches('Sam Speed') ? 'mine' : 'not mine'}</p>;
}

function renderBoth() {
  return render(
    <>
      <FindMyName />
      <Probe />
    </>,
  );
}

describe('FindMyName', () => {
  beforeEach(() => {
    localStorage.clear();
  });

  it('keeps the typed name on the phone and matches a driver by part of the name', () => {
    renderBoth();
    const box = screen.getByLabelText('Find my name');
    fireEvent.change(box, { target: { value: ' sam  spe ' } });
    expect(localStorage.getItem('rctc.myName')).toBe(' sam  spe ');
    expect(screen.getByText('mine')).toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: 'Clear my name' }));
    expect(localStorage.getItem('rctc.myName')).toBeNull();
    expect(screen.getByText('not mine')).toBeInTheDocument();
  });

  it('lets a space be typed and matches whole words by their start, not across words or inside them', () => {
    expect(nameMatches('sam ', 'Sam Speed')).toBe(true);
    expect(nameMatches('sam sp', 'Sam Speed')).toBe(true);
    expect(nameMatches('ms', 'Sam Speed')).toBe(false);
    expect(nameMatches('li', 'Alice Phil')).toBe(false);
    expect(nameMatches('zoe', 'Zoë Smith')).toBe(true);
    expect(nameMatches('s', 'Sam')).toBe(false);
  });
});
