/** Whether the browser's own voice is still saying or holding lines, for a caller that would rather drop a call than queue it. */
export function browserVoiceBusy(): boolean {
  return typeof window !== 'undefined' && !!window.speechSynthesis
    && (window.speechSynthesis.speaking || window.speechSynthesis.pending);
}

/** Stops the browser's own voice and forgets every line it was holding. */
export function cancelBrowserSpeech() {
  if (typeof window !== 'undefined') window.speechSynthesis?.cancel();
}

/** Says the text with the browser's own voice, when it has one (AUDIO-11). {@code rate} is 1 for normal speed. */
export function speakWithBrowser(text: string, volume = 1, rate = 1) {
  if (typeof window === 'undefined' || !window.speechSynthesis) return;
  const utterance = new SpeechSynthesisUtterance(text);
  utterance.volume = volume;
  utterance.rate = rate;
  window.speechSynthesis.speak(utterance);
}
