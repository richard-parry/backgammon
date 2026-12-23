import { Injectable } from '@angular/core';

export type SoundType = 'diceRoll' | 'move' | 'hit' | 'bearOff';

@Injectable({ providedIn: 'root' })
export class SoundEffectsService {
  private audioContext: AudioContext | null = null;

  private getAudioContext(): AudioContext | null {
    if (typeof window === 'undefined') return null;
    const AudioCtx =
      window.AudioContext ||
      (window as unknown as { webkitAudioContext?: typeof AudioContext }).webkitAudioContext;
    if (!AudioCtx) return null;
    if (!this.audioContext) {
      this.audioContext = new AudioCtx();
    }
    if (this.audioContext.state === 'suspended') {
      void this.audioContext.resume();
    }
    return this.audioContext;
  }

  private playWoodClick(ctx: AudioContext, startTime: number, freq: number, volume: number, duration = 0.05): void {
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

  private playNoiseBurst(ctx: AudioContext, startTime: number, duration: number, centerFreq: number, volume: number): void {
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

  play(type: SoundType, enabled: boolean): void {
    if (!enabled) return;
    const ctx = this.getAudioContext();
    if (!ctx) return;
    const now = ctx.currentTime;

    switch (type) {
      case 'diceRoll':
        [0, 0.055, 0.115, 0.17, 0.235].forEach((offset, idx) => {
          const t = now + offset;
          const freq = 520 + ((idx * 137) % 340);
          const vol = 0.16 - idx * 0.015;
          this.playWoodClick(ctx, t, freq, vol, 0.04);
          this.playNoiseBurst(ctx, t, 0.045, 1600 + idx * 180, vol * 0.75);
        });
        break;
      case 'move':
        this.playWoodClick(ctx, now, 310, 0.22, 0.065);
        this.playNoiseBurst(ctx, now, 0.035, 950, 0.08);
        break;
      case 'hit':
        this.playWoodClick(ctx, now, 460, 0.28, 0.055);
        this.playNoiseBurst(ctx, now, 0.06, 1900, 0.2);
        this.playWoodClick(ctx, now + 0.045, 175, 0.24, 0.09);
        break;
      case 'bearOff':
        [523.25, 659.25].forEach((freq, idx) => {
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
        break;
    }
  }
}
