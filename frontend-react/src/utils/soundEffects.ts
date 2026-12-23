type SoundType = 'diceRoll' | 'move' | 'hit' | 'bearOff';

let audioContext: AudioContext | null = null;

function getAudioContext(): AudioContext | null {
  if (typeof window === 'undefined') {
    return null;
  }
  const AudioCtx =
    window.AudioContext ||
    (window as unknown as { webkitAudioContext?: typeof AudioContext }).webkitAudioContext;
  if (!AudioCtx) {
    return null;
  }
  if (!audioContext) {
    audioContext = new AudioCtx();
  }
  if (audioContext.state === 'suspended') {
    void audioContext.resume();
  }
  return audioContext;
}

function playWoodClick(ctx: AudioContext, startTime: number, freq: number, volume: number, duration = 0.05) {
  const osc = ctx.createOscillator();
  const gain = ctx.createGain();

  osc.type = 'triangle';
  osc.frequency.setValueAtTime(freq, startTime);
  osc.frequency.exponentialRampToValueAtTime(Math.max(60, freq * 0.45), startTime + duration);

  gain.gain.setValueAtTime(0.001, startTime);
  gain.gain.linearRampToValueAtTime(volume, startTime + 0.004);
  gain.gain.exponentialRampToValueAtTime(0.001, startTime + duration);

  osc.connect(gain);
  gain.connect(ctx.destination);

  osc.start(startTime);
  osc.stop(startTime + duration + 0.01);
}

function playNoiseBurst(ctx: AudioContext, startTime: number, duration: number, centerFreq: number, volume: number) {
  const sampleCount = Math.max(1, Math.floor(ctx.sampleRate * duration));
  const buffer = ctx.createBuffer(1, sampleCount, ctx.sampleRate);
  const data = buffer.getChannelData(0);
  for (let i = 0; i < sampleCount; i++) {
    data[i] = (Math.random() * 2 - 1) * Math.exp(-i / (sampleCount * 0.35));
  }

  const source = ctx.createBufferSource();
  source.buffer = buffer;

  const filter = ctx.createBiquadFilter();
  filter.type = 'bandpass';
  filter.frequency.setValueAtTime(centerFreq, startTime);
  filter.Q.setValueAtTime(1.8, startTime);

  const gain = ctx.createGain();
  gain.gain.setValueAtTime(volume, startTime);
  gain.gain.exponentialRampToValueAtTime(0.001, startTime + duration);

  source.connect(filter);
  filter.connect(gain);
  gain.connect(ctx.destination);

  source.start(startTime);
  source.stop(startTime + duration + 0.01);
}

function playDiceRollSound(ctx: AudioContext) {
  const now = ctx.currentTime;
  const offsets = [0, 0.055, 0.115, 0.17, 0.235];
  offsets.forEach((offset, idx) => {
    const t = now + offset;
    const freq = 520 + ((idx * 137) % 340);
    const vol = 0.16 - idx * 0.015;
    playWoodClick(ctx, t, freq, vol, 0.04);
    playNoiseBurst(ctx, t, 0.045, 1600 + idx * 180, vol * 0.75);
  });
}

function playMoveSound(ctx: AudioContext) {
  const now = ctx.currentTime;
  playWoodClick(ctx, now, 310, 0.22, 0.065);
  playNoiseBurst(ctx, now, 0.035, 950, 0.08);
}

function playHitSound(ctx: AudioContext) {
  const now = ctx.currentTime;
  // Sharp impact + low knock to distinguish a blot hit from a regular move
  playWoodClick(ctx, now, 460, 0.28, 0.055);
  playNoiseBurst(ctx, now, 0.06, 1900, 0.2);
  playWoodClick(ctx, now + 0.045, 175, 0.24, 0.09);
}

function playBearOffSound(ctx: AudioContext) {
  const now = ctx.currentTime;
  // Warm two-note ascending chime
  const notes = [523.25, 659.25];
  notes.forEach((freq, idx) => {
    const t = now + idx * 0.085;
    const osc = ctx.createOscillator();
    const gain = ctx.createGain();

    osc.type = 'sine';
    osc.frequency.setValueAtTime(freq, t);

    gain.gain.setValueAtTime(0.001, t);
    gain.gain.linearRampToValueAtTime(0.18, t + 0.01);
    gain.gain.exponentialRampToValueAtTime(0.001, t + 0.22);

    osc.connect(gain);
    gain.connect(ctx.destination);

    osc.start(t);
    osc.stop(t + 0.24);
  });
}

export function playSoundEffect(type: SoundType, enabled: boolean): void {
  if (!enabled) {
    return;
  }
  const ctx = getAudioContext();
  if (!ctx) {
    return;
  }

  switch (type) {
    case 'diceRoll':
      playDiceRollSound(ctx);
      break;
    case 'move':
      playMoveSound(ctx);
      break;
    case 'hit':
      playHitSound(ctx);
      break;
    case 'bearOff':
      playBearOffSound(ctx);
      break;
  }
}
