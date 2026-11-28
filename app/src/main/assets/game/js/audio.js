export class SoundAndVoiceEngine {
  constructor() {
    this.ctx = null;
    this.masterGain = null;
    this.compressor = null;
    this.noiseBuffer = null;

    this.localStream = null;
    this.micAnalyser = null;
    this.micData = null;
    this.micEnabled = false;
    this.micLevel = 0;

    // Peer spatial nodes: peerId -> { source, filter, panner, gain }
    this.peerVoices = new Map();

    // Rolling recorded clips of teammates' voices for Skinwalker mimicry
    this.mimicClips = [];
    this.recorders = new Map();

    // Dedicated 3D monster & stalker audio buses
    this.monsterPanner = null;
    this.monsterFilter = null;
    this.stalkerPanner = null;

    this.lastStepAt = 0;
    this.lastMonsterStepAt = 0;
    this.lastStalkerPulseAt = 0;
    this.lastCrawlerAt = 0;
    this.lastHeavyStepAt = 0;
    this.lastHeartbeatAt = 0;
    this.lastBreathAt = 0;
    this.lastMusicBeatAt = 0;
    this.lastCreakAt = 0;
    this.musicBeatIndex = 0;
    this.musicIntensity = 0; // 0 = calm/exploration, 0.5 = tension, 1 = chase/escape

    this.ambienceStarted = false;
    this.droneGain = null;
    this.tensionGain = null;
    this.alarmInterval = null;
  }

  ensureContext() {
    if (!this.ctx) {
      const AC = window.AudioContext || window.webkitAudioContext;
      this.ctx = new AC();

      // Master Dynamics Compressor + Loudness Gain so mobile speakers sound punchy without clipping
      this.compressor = this.ctx.createDynamicsCompressor();
      this.compressor.threshold.value = -14;
      this.compressor.knee.value = 18;
      this.compressor.ratio.value = 4.5;
      this.compressor.attack.value = 0.004;
      this.compressor.release.value = 0.18;

      this.masterGain = this.ctx.createGain();
      this.masterGain.gain.value = 1.85;

      this.compressor.connect(this.masterGain);
      this.masterGain.connect(this.ctx.destination);

      // Shared 1-second white noise buffer for concrete footsteps, breathing & static bursts
      const sr = this.ctx.sampleRate;
      this.noiseBuffer = this.ctx.createBuffer(1, sr, sr);
      const nd = this.noiseBuffer.getChannelData(0);
      for (let i = 0; i < sr; i++) {
        nd[i] = Math.random() * 2 - 1;
      }

      // Yanki-01 3D Panner + Radio Bandpass
      this.monsterFilter = this.ctx.createBiquadFilter();
      this.monsterFilter.type = 'bandpass';
      this.monsterFilter.frequency.value = 1150;
      this.monsterFilter.Q.value = 1.9;

      this.monsterPanner = this.ctx.createPanner();
      this.monsterPanner.panningModel = 'HRTF';
      this.monsterPanner.distanceModel = 'inverse';
      this.monsterPanner.refDistance = 3.0;
      this.monsterPanner.maxDistance = 34;
      this.monsterPanner.rolloffFactor = 1.25;

      this.monsterFilter.connect(this.monsterPanner);
      this.monsterPanner.connect(this.compressor);

      // Golge-04 3D Panner
      this.stalkerPanner = this.ctx.createPanner();
      this.stalkerPanner.panningModel = 'HRTF';
      this.stalkerPanner.distanceModel = 'inverse';
      this.stalkerPanner.refDistance = 2.6;
      this.stalkerPanner.maxDistance = 30;
      this.stalkerPanner.rolloffFactor = 1.3;
      this.stalkerPanner.connect(this.compressor);
    }
    if (this.ctx.state === 'suspended') {
      this.ctx.resume().catch(() => {});
    }
    if (!this.ambienceStarted) {
      this.startAmbience();
    }
  }

  getBus() {
    return this.compressor || (this.ctx && this.ctx.destination);
  }

  startAmbience() {
    if (!this.ctx || this.ambienceStarted) return;
    this.ambienceStarted = true;
    const bus = this.getBus();

    // Layer 1: Sub-bass industrial bunker generator hum + ventilation rumble
    const osc1 = this.ctx.createOscillator();
    const osc2 = this.ctx.createOscillator();
    const lp = this.ctx.createBiquadFilter();
    this.droneGain = this.ctx.createGain();
    osc1.type = 'sawtooth';
    osc1.frequency.value = 46;
    osc2.type = 'triangle';
    osc2.frequency.value = 69.2;
    lp.type = 'lowpass';
    lp.frequency.value = 155;
    this.droneGain.gain.value = 0.14;
    osc1.connect(lp);
    osc2.connect(lp);
    lp.connect(this.droneGain);
    this.droneGain.connect(bus);
    osc1.start();
    osc2.start();

    // Continuous faint ventilation air hiss
    if (this.noiseBuffer) {
      const ventSrc = this.ctx.createBufferSource();
      ventSrc.buffer = this.noiseBuffer;
      ventSrc.loop = true;
      const ventBp = this.ctx.createBiquadFilter();
      ventBp.type = 'bandpass';
      ventBp.frequency.value = 340;
      ventBp.Q.value = 0.9;
      const ventGain = this.ctx.createGain();
      ventGain.gain.value = 0.032;
      ventSrc.connect(ventBp);
      ventBp.connect(ventGain);
      ventGain.connect(bus);
      ventSrc.start();
    }

    // Layer 2: Dissonant horror string/pad tension layer (modulated by proximity/chase)
    const tOsc1 = this.ctx.createOscillator();
    const tOsc2 = this.ctx.createOscillator();
    const bp = this.ctx.createBiquadFilter();
    this.tensionGain = this.ctx.createGain();
    tOsc1.type = 'sawtooth';
    tOsc1.frequency.value = 146.83; // D3
    tOsc2.type = 'sawtooth';
    tOsc2.frequency.value = 155.56; // Eb3 (minor second horror clash)
    bp.type = 'bandpass';
    bp.frequency.value = 460;
    bp.Q.value = 1.3;
    this.tensionGain.gain.value = 0.0;
    tOsc1.connect(bp);
    tOsc2.connect(bp);
    bp.connect(this.tensionGain);
    this.tensionGain.connect(bus);
    tOsc1.start();
    tOsc2.start();
  }

  updateAdaptiveMusic(nowMs, closestThreatDist, isChase, alarmActive) {
    if (!this.ctx || !this.tensionGain) return;

    const targetIntensity =
      isChase || alarmActive
        ? 1.0
        : closestThreatDist < 15
        ? Math.max(0.28, 1.0 - (closestThreatDist - 4) / 14)
        : 0.1;

    this.musicIntensity += (targetIntensity - this.musicIntensity) * 0.08;
    const now = this.ctx.currentTime;
    this.tensionGain.gain.setTargetAtTime(this.musicIntensity * 0.11, now, 0.25);

    // Rhythmic horror pulse / chase percussion
    const beatMs = isChase || alarmActive ? 235 : closestThreatDist < 13 ? 450 : 950;
    if (nowMs - this.lastMusicBeatAt >= beatMs && this.musicIntensity > 0.16) {
      this.lastMusicBeatAt = nowMs;
      this.musicBeatIndex = (this.musicBeatIndex + 1) % 8;
      this.triggerMusicPulse(isChase || alarmActive, this.musicBeatIndex, this.musicIntensity);
    }

    // Occasional creepy distant bunker metal groan
    if (nowMs - this.lastCreakAt > 11500 && Math.random() < 0.03) {
      this.lastCreakAt = nowMs;
      this.playAmbientCreak();
    }
  }

  playAmbientCreak() {
    if (!this.ctx) return;
    const now = this.ctx.currentTime;
    const bus = this.getBus();
    const osc = this.ctx.createOscillator();
    const bp = this.ctx.createBiquadFilter();
    const g = this.ctx.createGain();
    const baseFreq = 115 + Math.random() * 80;
    osc.type = 'sawtooth';
    osc.frequency.setValueAtTime(baseFreq, now);
    osc.frequency.linearRampToValueAtTime(baseFreq * 0.62, now + 0.9);
    bp.type = 'bandpass';
    bp.frequency.value = 380;
    bp.Q.value = 4.5;
    g.gain.setValueAtTime(0.001, now);
    g.gain.linearRampToValueAtTime(0.085, now + 0.22);
    g.gain.exponentialRampToValueAtTime(0.001, now + 0.95);
    osc.connect(bp);
    bp.connect(g);
    g.connect(bus);
    osc.start(now);
    osc.stop(now + 1.0);
  }

  triggerMusicPulse(isChase, step, intensity) {
    if (!this.ctx) return;
    const now = this.ctx.currentTime;
    const bus = this.getBus();

    // Deep sub kick on downbeats
    if (step % 2 === 0 || isChase) {
      const kick = this.ctx.createOscillator();
      const kg = this.ctx.createGain();
      kick.type = 'sine';
      kick.frequency.setValueAtTime(isChase ? 120 : 88, now);
      kick.frequency.exponentialRampToValueAtTime(28, now + 0.16);
      kg.gain.setValueAtTime(0.14 + intensity * 0.22, now);
      kg.gain.exponentialRampToValueAtTime(0.001, now + 0.18);
      kick.connect(kg);
      kg.connect(bus);
      kick.start(now);
      kick.stop(now + 0.19);
    }

    // Metallic industrial chase hit + eerie minor arpeggio
    if (isChase) {
      const arpNotes = [110, 116.54, 146.83, 138.59, 110, 164.81, 155.56, 116.54];
      const bass = this.ctx.createOscillator();
      const bg = this.ctx.createGain();
      const lp = this.ctx.createBiquadFilter();
      bass.type = 'sawtooth';
      bass.frequency.setValueAtTime(arpNotes[step], now);
      lp.type = 'lowpass';
      lp.frequency.setValueAtTime(760, now);
      bg.gain.setValueAtTime(0.14, now);
      bg.gain.exponentialRampToValueAtTime(0.001, now + 0.19);
      bass.connect(lp);
      lp.connect(bg);
      bg.connect(bus);
      bass.start(now);
      bass.stop(now + 0.2);
    }
  }

  async initMic(enabled) {
    this.micEnabled = enabled;
    if (!enabled) {
      this.stopMic();
      return null;
    }
    this.ensureContext();
    try {
      if (!this.localStream) {
        this.localStream = await navigator.mediaDevices.getUserMedia({
          audio: {
            echoCancellation: true,
            noiseSuppression: true,
            autoGainControl: true,
          },
          video: false,
        });
        const src = this.ctx.createMediaStreamSource(this.localStream);
        this.micAnalyser = this.ctx.createAnalyser();
        this.micAnalyser.fftSize = 256;
        this.micData = new Uint8Array(this.micAnalyser.frequencyBinCount);
        src.connect(this.micAnalyser);
      }
      this.localStream.getAudioTracks().forEach((t) => {
        t.enabled = true;
      });
      return this.localStream;
    } catch (err) {
      this.micEnabled = false;
      return null;
    }
  }

  setMicEnabled(enabled) {
    this.micEnabled = enabled;
    if (this.localStream) {
      this.localStream.getAudioTracks().forEach((t) => {
        t.enabled = enabled;
      });
    }
    if (!enabled) this.micLevel = 0;
  }

  stopMic() {
    this.micEnabled = false;
    this.micLevel = 0;
    if (this.localStream) {
      this.localStream.getTracks().forEach((t) => t.stop());
      this.localStream = null;
    }
  }

  sampleMicLevel() {
    if (!this.micEnabled || !this.micAnalyser || !this.micData) {
      this.micLevel = 0;
      return 0;
    }
    this.micAnalyser.getByteTimeDomainData(this.micData);
    let sum = 0;
    for (let i = 0; i < this.micData.length; i++) {
      const v = (this.micData[i] - 128) / 128;
      sum += v * v;
    }
    const rms = Math.sqrt(sum / this.micData.length);
    this.micLevel = Math.min(1, rms * 3.8);
    return this.micLevel;
  }

  attachRemoteVoice(peerId, speakerName, stream) {
    this.ensureContext();
    this.detachRemoteVoice(peerId);
    try {
      const source = this.ctx.createMediaStreamSource(stream);
      const filter = this.ctx.createBiquadFilter();
      filter.type = 'lowpass';
      filter.frequency.value = 16000;

      const panner = this.ctx.createPanner();
      panner.panningModel = 'HRTF';
      panner.distanceModel = 'inverse';
      panner.refDistance = 2.4;
      panner.maxDistance = 26;
      panner.rolloffFactor = 1.5;

      const gain = this.ctx.createGain();
      gain.gain.value = 1.45;

      source.connect(filter);
      filter.connect(panner);
      panner.connect(gain);
      gain.connect(this.getBus());

      this.peerVoices.set(peerId, { source, filter, panner, gain, speakerName });
      this.startMimicBuffer(peerId, speakerName, stream);
    } catch (_) {}
  }

  startMimicBuffer(peerId, speakerName, stream) {
    if (typeof MediaRecorder === 'undefined') return;
    try {
      const rec = new MediaRecorder(stream);
      rec.ondataavailable = (ev) => {
        if (ev.data && ev.data.size > 1500) {
          const url = URL.createObjectURL(ev.data);
          this.mimicClips.push({ peerId, speakerName, url, createdAt: Date.now() });
          if (this.mimicClips.length > 6) {
            const old = this.mimicClips.shift();
            URL.revokeObjectURL(old.url);
          }
        }
      };
      rec.start(2600);
      this.recorders.set(peerId, rec);
    } catch (_) {}
  }

  detachRemoteVoice(peerId) {
    const rec = this.recorders.get(peerId);
    if (rec && rec.state !== 'inactive') {
      try { rec.stop(); } catch (_) {}
    }
    this.recorders.delete(peerId);
    const node = this.peerVoices.get(peerId);
    if (node) {
      try {
        node.source.disconnect();
        node.gain.disconnect();
      } catch (_) {}
      this.peerVoices.delete(peerId);
    }
  }

  updateListener(pos, forward, up) {
    if (!this.ctx) return;
    const l = this.ctx.listener;
    if (l.positionX) {
      l.positionX.value = pos.x;
      l.positionY.value = pos.y;
      l.positionZ.value = pos.z;
      l.forwardX.value = forward.x;
      l.forwardY.value = forward.y;
      l.forwardZ.value = forward.z;
      l.upX.value = up.x;
      l.upY.value = up.y;
      l.upZ.value = up.z;
    } else {
      l.setPosition(pos.x, pos.y, pos.z);
      l.setOrientation(forward.x, forward.y, forward.z, up.x, up.y, up.z);
    }
  }

  updatePeerPosition(peerId, x, y, z, occluded, alive) {
    const node = this.peerVoices.get(peerId);
    if (!node) return;
    if (node.panner.positionX) {
      node.panner.positionX.value = x;
      node.panner.positionY.value = y;
      node.panner.positionZ.value = z;
    } else {
      node.panner.setPosition(x, y, z);
    }
    node.filter.frequency.value = occluded ? 620 : 16000;
    node.gain.gain.value = alive ? 1.45 : 0.0;
  }

  updateMonsterPosition(x, y, z) {
    if (!this.monsterPanner) return;
    if (this.monsterPanner.positionX) {
      this.monsterPanner.positionX.value = x;
      this.monsterPanner.positionY.value = y;
      this.monsterPanner.positionZ.value = z;
    } else {
      this.monsterPanner.setPosition(x, y, z);
    }
  }

  updateStalkerPosition(x, y, z) {
    if (!this.stalkerPanner) return;
    if (this.stalkerPanner.positionX) {
      this.stalkerPanner.positionX.value = x;
      this.stalkerPanner.positionY.value = y;
      this.stalkerPanner.positionZ.value = z;
    } else {
      this.stalkerPanner.setPosition(x, y, z);
    }
  }

  playMonsterFootstep(dist, isChasing) {
    const nowMs = performance.now();
    const interval = isChasing ? 300 : 590;
    if (dist > 25 || nowMs - this.lastMonsterStepAt < interval) return;
    this.lastMonsterStepAt = nowMs;
    if (!this.ctx || !this.monsterPanner) return;

    const now = this.ctx.currentTime;
    const osc = this.ctx.createOscillator();
    const g = this.ctx.createGain();
    osc.type = 'triangle';
    osc.frequency.setValueAtTime(isChasing ? 92 : 68, now);
    osc.frequency.exponentialRampToValueAtTime(22, now + 0.19);
    g.gain.setValueAtTime(isChasing ? 0.65 : 0.36, now);
    g.gain.exponentialRampToValueAtTime(0.001, now + 0.21);
    osc.connect(g);
    g.connect(this.monsterPanner);
    osc.start(now);
    osc.stop(now + 0.22);

    // Claw / bone scrape over concrete
    if (this.noiseBuffer) {
      const ns = this.ctx.createBufferSource();
      ns.buffer = this.noiseBuffer;
      const bp = this.ctx.createBiquadFilter();
      bp.type = 'bandpass';
      bp.frequency.value = isChasing ? 1600 : 1100;
      const ng = this.ctx.createGain();
      ng.gain.setValueAtTime(isChasing ? 0.22 : 0.1, now);
      ng.gain.exponentialRampToValueAtTime(0.001, now + 0.09);
      ns.connect(bp);
      bp.connect(ng);
      ng.connect(this.monsterPanner);
      ns.start(now);
      ns.stop(now + 0.1);
    }
  }

  playStalkerSonar(dist, alert) {
    const nowMs = performance.now();
    const interval = alert ? 500 : 1550;
    if (dist > 24 || nowMs - this.lastStalkerPulseAt < interval) return;
    this.lastStalkerPulseAt = nowMs;
    if (!this.ctx || !this.stalkerPanner) return;

    const now = this.ctx.currentTime;
    const osc = this.ctx.createOscillator();
    const g = this.ctx.createGain();
    osc.type = alert ? 'sawtooth' : 'sine';
    osc.frequency.setValueAtTime(alert ? 1560 : 940, now);
    osc.frequency.exponentialRampToValueAtTime(alert ? 660 : 390, now + 0.2);
    g.gain.setValueAtTime(alert ? 0.42 : 0.22, now);
    g.gain.exponentialRampToValueAtTime(0.001, now + 0.22);
    osc.connect(g);
    g.connect(this.stalkerPanner);
    osc.start(now);
    osc.stop(now + 0.23);
  }

  playSkinwalkerMimic(preferredSpeakerName) {
    this.ensureContext();
    const clip =
      this.mimicClips.find((c) => c.speakerName === preferredSpeakerName) ||
      this.mimicClips[this.mimicClips.length - 1];

    if (clip) {
      const audio = new Audio(clip.url);
      audio.playbackRate = 0.88;
      try {
        const src = this.ctx.createMediaElementSource(audio);
        src.connect(this.monsterFilter);
        audio.play().catch(() => {});
        return clip.speakerName;
      } catch (_) {}
    }

    const now = this.ctx.currentTime;
    const notes = [290, 240, 315, 210];
    notes.forEach((freq, idx) => {
      const osc = this.ctx.createOscillator();
      const g = this.ctx.createGain();
      osc.type = 'triangle';
      osc.frequency.setValueAtTime(freq, now + idx * 0.24);
      osc.frequency.exponentialRampToValueAtTime(freq * 0.78, now + idx * 0.24 + 0.2);
      g.gain.setValueAtTime(0.001, now + idx * 0.24);
      g.gain.linearRampToValueAtTime(0.42, now + idx * 0.24 + 0.04);
      g.gain.exponentialRampToValueAtTime(0.001, now + idx * 0.24 + 0.22);
      osc.connect(g);
      g.connect(this.monsterFilter);
      osc.start(now + idx * 0.24);
      osc.stop(now + idx * 0.24 + 0.23);
    });
    return preferredSpeakerName || 'Bilinmeyen Frekans';
  }

  playFootstep(sprinting, crouching, exhausted = false) {
    const nowMs = performance.now();
    const interval = sprinting ? 275 : crouching ? 650 : exhausted ? 540 : 435;
    if (nowMs - this.lastStepAt < interval) return false;
    this.lastStepAt = nowMs;
    this.ensureContext();

    const now = this.ctx.currentTime;
    const bus = this.getBus();
    const pitchJitter = 0.92 + Math.random() * 0.16;

    // 1. Heavy boot heel thud
    const osc = this.ctx.createOscillator();
    const g = this.ctx.createGain();
    osc.type = 'sine';
    osc.frequency.setValueAtTime((crouching ? 66 : sprinting ? 124 : 98) * pitchJitter, now);
    osc.frequency.exponentialRampToValueAtTime(28, now + 0.1);
    g.gain.setValueAtTime(crouching ? 0.08 : sprinting ? 0.34 : 0.20, now);
    g.gain.exponentialRampToValueAtTime(0.001, now + 0.12);
    osc.connect(g);
    g.connect(bus);
    osc.start(now);
    osc.stop(now + 0.13);

    // 2. Concrete grit / gravel crunch
    if (this.noiseBuffer) {
      const ns = this.ctx.createBufferSource();
      ns.buffer = this.noiseBuffer;
      const bp = this.ctx.createBiquadFilter();
      bp.type = 'bandpass';
      bp.frequency.value = (crouching ? 800 : sprinting ? 1750 : 1300) * pitchJitter;
      bp.Q.value = 1.4;
      const ng = this.ctx.createGain();
      ng.gain.setValueAtTime(crouching ? 0.035 : sprinting ? 0.16 : 0.095, now);
      ng.gain.exponentialRampToValueAtTime(0.001, now + 0.065);
      ns.connect(bp);
      bp.connect(ng);
      ng.connect(bus);
      ns.start(now, Math.random() * 0.4, 0.07);
    }

    return true;
  }

  playHeartbeat(distance, exhausted = false) {
    const nowMs = performance.now();
    const rate = exhausted
      ? 430
      : Math.max(290, Math.min(1020, distance * 70));
    if (nowMs - this.lastHeartbeatAt < rate) return;
    this.lastHeartbeatAt = nowMs;
    this.ensureContext();

    const now = this.ctx.currentTime;
    const bus = this.getBus();
    const baseVol = exhausted
      ? 0.32
      : Math.max(0.10, 0.44 - distance * 0.022);

    [0, 0.14].forEach((offset, i) => {
      const osc = this.ctx.createOscillator();
      const g = this.ctx.createGain();
      osc.type = 'sine';
      osc.frequency.setValueAtTime(i === 0 ? 62 : 52, now + offset);
      osc.frequency.exponentialRampToValueAtTime(25, now + offset + 0.12);
      g.gain.setValueAtTime(baseVol * (i === 0 ? 1.0 : 0.78), now + offset);
      g.gain.exponentialRampToValueAtTime(0.001, now + offset + 0.14);
      osc.connect(g);
      g.connect(bus);
      osc.start(now + offset);
      osc.stop(now + offset + 0.15);
    });
  }

  playExhaustedBreath(heavy = false) {
    const nowMs = performance.now();
    const cooldown = heavy ? 880 : 1250;
    if (nowMs - this.lastBreathAt < cooldown) return;
    this.lastBreathAt = nowMs;
    this.ensureContext();
    if (!this.noiseBuffer) return;

    const now = this.ctx.currentTime;
    const bus = this.getBus();

    // Realistic ragged inhale -> exhale panting breath
    [
      { delay: 0, dur: 0.22, freq: 860, amp: heavy ? 0.16 : 0.09 },
      { delay: 0.28, dur: 0.34, freq: 580, amp: heavy ? 0.24 : 0.13 },
    ].forEach((phase) => {
      const src = this.ctx.createBufferSource();
      src.buffer = this.noiseBuffer;
      const bp = this.ctx.createBiquadFilter();
      bp.type = 'bandpass';
      bp.frequency.setValueAtTime(phase.freq, now + phase.delay);
      bp.Q.value = 1.6;
      const g = this.ctx.createGain();
      g.gain.setValueAtTime(0.001, now + phase.delay);
      g.gain.linearRampToValueAtTime(phase.amp, now + phase.delay + 0.07);
      g.gain.exponentialRampToValueAtTime(0.001, now + phase.delay + phase.dur);
      src.connect(bp);
      bp.connect(g);
      g.connect(bus);
      src.start(now + phase.delay, Math.random() * 0.4, phase.dur + 0.02);
    });
  }

  playClick(pitch = 680) {
    this.ensureContext();
    const now = this.ctx.currentTime;
    const osc = this.ctx.createOscillator();
    const g = this.ctx.createGain();
    osc.type = 'square';
    osc.frequency.setValueAtTime(pitch, now);
    g.gain.setValueAtTime(0.18, now);
    g.gain.exponentialRampToValueAtTime(0.001, now + 0.055);
    osc.connect(g);
    g.connect(this.getBus());
    osc.start(now);
    osc.stop(now + 0.06);
  }

  playPickup(isGood = true) {
    this.ensureContext();
    const now = this.ctx.currentTime;
    const osc = this.ctx.createOscillator();
    const g = this.ctx.createGain();
    osc.type = 'sine';
    osc.frequency.setValueAtTime(isGood ? 520 : 220, now);
    osc.frequency.exponentialRampToValueAtTime(isGood ? 960 : 140, now + 0.18);
    g.gain.setValueAtTime(0.26, now);
    g.gain.exponentialRampToValueAtTime(0.001, now + 0.2);
    osc.connect(g);
    g.connect(this.getBus());
    osc.start(now);
    osc.stop(now + 0.21);
  }

  playLockerDoor(entering) {
    this.ensureContext();
    const now = this.ctx.currentTime;
    const osc = this.ctx.createOscillator();
    const g = this.ctx.createGain();
    osc.type = 'triangle';
    osc.frequency.setValueAtTime(entering ? 195 : 250, now);
    osc.frequency.exponentialRampToValueAtTime(entering ? 70 : 105, now + 0.18);
    g.gain.setValueAtTime(0.32, now);
    g.gain.exponentialRampToValueAtTime(0.001, now + 0.2);
    osc.connect(g);
    g.connect(this.getBus());
    osc.start(now);
    osc.stop(now + 0.21);
  }

  playRadioLog() {
    this.ensureContext();
    const now = this.ctx.currentTime;
    [880, 1240, 960].forEach((freq, idx) => {
      const osc = this.ctx.createOscillator();
      const g = this.ctx.createGain();
      osc.type = 'sine';
      osc.frequency.setValueAtTime(freq, now + idx * 0.06);
      g.gain.setValueAtTime(0.18, now + idx * 0.06);
      g.gain.exponentialRampToValueAtTime(0.001, now + idx * 0.06 + 0.055);
      osc.connect(g);
      g.connect(this.getBus());
      osc.start(now + idx * 0.06);
      osc.stop(now + idx * 0.06 + 0.06);
    });
  }

  playPowerUp() {
    this.ensureContext();
    const now = this.ctx.currentTime;
    const osc = this.ctx.createOscillator();
    const g = this.ctx.createGain();
    osc.type = 'sawtooth';
    osc.frequency.setValueAtTime(75, now);
    osc.frequency.exponentialRampToValueAtTime(260, now + 0.65);
    g.gain.setValueAtTime(0.24, now);
    g.gain.exponentialRampToValueAtTime(0.001, now + 0.72);
    osc.connect(g);
    g.connect(this.getBus());
    osc.start(now);
    osc.stop(now + 0.75);
  }

  startEmergencySiren() {
    if (this.alarmInterval) return;
    this.ensureContext();
    const playBlip = () => {
      if (!this.ctx) return;
      const now = this.ctx.currentTime;
      const osc = this.ctx.createOscillator();
      const g = this.ctx.createGain();
      osc.type = 'sawtooth';
      osc.frequency.setValueAtTime(520, now);
      osc.frequency.linearRampToValueAtTime(780, now + 0.35);
      osc.frequency.linearRampToValueAtTime(480, now + 0.75);
      g.gain.setValueAtTime(0.11, now);
      g.gain.exponentialRampToValueAtTime(0.001, now + 0.78);
      osc.connect(g);
      g.connect(this.getBus());
      osc.start(now);
      osc.stop(now + 0.8);
    };
    playBlip();
    this.alarmInterval = setInterval(playBlip, 2400);
  }

  stopEmergencySiren() {
    if (this.alarmInterval) {
      clearInterval(this.alarmInterval);
      this.alarmInterval = null;
    }
  }

  playDamageHit() {
    this.ensureContext();
    const now = this.ctx.currentTime;
    [105, 162, 235].forEach((f) => {
      const osc = this.ctx.createOscillator();
      const g = this.ctx.createGain();
      osc.type = 'sawtooth';
      osc.frequency.setValueAtTime(f, now);
      osc.frequency.exponentialRampToValueAtTime(42, now + 0.28);
      g.gain.setValueAtTime(0.36, now);
      g.gain.exponentialRampToValueAtTime(0.001, now + 0.32);
      osc.connect(g);
      g.connect(this.getBus());
      osc.start(now);
      osc.stop(now + 0.33);
    });
  }

  playDoorSound(opening = true, denied = false) {
    this.ensureContext();
    const now = this.ctx.currentTime;
    const bus = this.getBus();
    if (denied) {
      [155, 115].forEach((freq, i) => {
        const osc = this.ctx.createOscillator();
        const g = this.ctx.createGain();
        osc.type = 'sawtooth';
        osc.frequency.setValueAtTime(freq, now + i * 0.08);
        g.gain.setValueAtTime(0.24, now + i * 0.08);
        g.gain.exponentialRampToValueAtTime(0.001, now + i * 0.08 + 0.075);
        osc.connect(g);
        g.connect(bus);
        osc.start(now + i * 0.08);
        osc.stop(now + i * 0.08 + 0.08);
      });
      return;
    }

    // Heavy hydraulic latch & metallic swing groan
    const osc = this.ctx.createOscillator();
    const g = this.ctx.createGain();
    osc.type = 'triangle';
    osc.frequency.setValueAtTime(opening ? 95 : 145, now);
    osc.frequency.exponentialRampToValueAtTime(opening ? 58 : 42, now + 0.34);
    g.gain.setValueAtTime(0.32, now);
    g.gain.exponentialRampToValueAtTime(0.001, now + 0.36);
    osc.connect(g);
    g.connect(bus);
    osc.start(now);
    osc.stop(now + 0.38);

    if (this.noiseBuffer) {
      const ns = this.ctx.createBufferSource();
      ns.buffer = this.noiseBuffer;
      const bp = this.ctx.createBiquadFilter();
      bp.type = 'bandpass';
      bp.frequency.value = opening ? 920 : 620;
      bp.Q.value = 1.6;
      const ng = this.ctx.createGain();
      ng.gain.setValueAtTime(0.14, now);
      ng.gain.exponentialRampToValueAtTime(0.001, now + 0.24);
      ns.connect(bp);
      bp.connect(ng);
      ng.connect(bus);
      ns.start(now, 0.1, 0.26);
    }
  }

  playKeycardScan(success = true) {
    this.ensureContext();
    const now = this.ctx.currentTime;
    const bus = this.getBus();
    const tones = success ? [760, 1140, 1520] : [220, 165];
    tones.forEach((f, idx) => {
      const osc = this.ctx.createOscillator();
      const g = this.ctx.createGain();
      osc.type = success ? 'sine' : 'square';
      osc.frequency.setValueAtTime(f, now + idx * 0.075);
      g.gain.setValueAtTime(success ? 0.22 : 0.20, now + idx * 0.075);
      g.gain.exponentialRampToValueAtTime(0.001, now + idx * 0.075 + 0.07);
      osc.connect(g);
      g.connect(bus);
      osc.start(now + idx * 0.075);
      osc.stop(now + idx * 0.075 + 0.075);
    });
  }

  playFlareIgnite() {
    this.ensureContext();
    const now = this.ctx.currentTime;
    const bus = this.getBus();
    if (this.noiseBuffer) {
      const ns = this.ctx.createBufferSource();
      ns.buffer = this.noiseBuffer;
      const hp = this.ctx.createBiquadFilter();
      hp.type = 'bandpass';
      hp.frequency.setValueAtTime(2400, now);
      hp.frequency.exponentialRampToValueAtTime(1100, now + 0.55);
      hp.Q.value = 1.1;
      const ng = this.ctx.createGain();
      ng.gain.setValueAtTime(0.01, now);
      ng.gain.linearRampToValueAtTime(0.32, now + 0.06);
      ng.gain.exponentialRampToValueAtTime(0.001, now + 0.58);
      ns.connect(hp);
      hp.connect(ng);
      ng.connect(bus);
      ns.start(now, 0, 0.6);
    }
    const pop = this.ctx.createOscillator();
    const pg = this.ctx.createGain();
    pop.type = 'triangle';
    pop.frequency.setValueAtTime(340, now);
    pop.frequency.exponentialRampToValueAtTime(95, now + 0.14);
    pg.gain.setValueAtTime(0.28, now);
    pg.gain.exponentialRampToValueAtTime(0.001, now + 0.15);
    pop.connect(pg);
    pg.connect(bus);
    pop.start(now);
    pop.stop(now + 0.16);
  }

  playTaserZap() {
    this.ensureContext();
    const now = this.ctx.currentTime;
    const bus = this.getBus();
    [420, 860, 1280].forEach((f, idx) => {
      const osc = this.ctx.createOscillator();
      const g = this.ctx.createGain();
      osc.type = 'sawtooth';
      osc.frequency.setValueAtTime(f, now);
      osc.frequency.linearRampToValueAtTime(f * (idx % 2 === 0 ? 1.55 : 0.68), now + 0.28);
      g.gain.setValueAtTime(0.24, now);
      g.gain.exponentialRampToValueAtTime(0.001, now + 0.30);
      osc.connect(g);
      g.connect(bus);
      osc.start(now);
      osc.stop(now + 0.32);
    });
    if (this.noiseBuffer) {
      const ns = this.ctx.createBufferSource();
      ns.buffer = this.noiseBuffer;
      const bp = this.ctx.createBiquadFilter();
      bp.type = 'highpass';
      bp.frequency.value = 1800;
      const ng = this.ctx.createGain();
      ng.gain.setValueAtTime(0.26, now);
      ng.gain.exponentialRampToValueAtTime(0.001, now + 0.25);
      ns.connect(bp);
      bp.connect(ng);
      ng.connect(bus);
      ns.start(now, 0.2, 0.26);
    }
  }

  playElectricSpark() {
    if (!this.ctx || !this.noiseBuffer) return;
    const now = this.ctx.currentTime;
    const bus = this.getBus();
    const ns = this.ctx.createBufferSource();
    ns.buffer = this.noiseBuffer;
    const bp = this.ctx.createBiquadFilter();
    bp.type = 'bandpass';
    bp.frequency.value = 3100;
    bp.Q.value = 2.0;
    const ng = this.ctx.createGain();
    ng.gain.setValueAtTime(0.14, now);
    ng.gain.exponentialRampToValueAtTime(0.001, now + 0.09);
    ns.connect(bp);
    bp.connect(ng);
    ng.connect(bus);
    ns.start(now, Math.random() * 0.5, 0.1);
  }

  playNpcVoice(friendly = true) {
    this.ensureContext();
    const now = this.ctx.currentTime;
    const bus = this.getBus();
    const notes = friendly ? [440, 554, 659] : [320, 290, 340];
    notes.forEach((f, idx) => {
      const osc = this.ctx.createOscillator();
      const g = this.ctx.createGain();
      osc.type = 'sine';
      osc.frequency.setValueAtTime(f, now + idx * 0.085);
      g.gain.setValueAtTime(0.16, now + idx * 0.085);
      g.gain.exponentialRampToValueAtTime(0.001, now + idx * 0.085 + 0.08);
      osc.connect(g);
      g.connect(bus);
      osc.start(now + idx * 0.085);
      osc.stop(now + idx * 0.085 + 0.085);
    });
  }

  playCrawlerHiss(dist, isChasing) {
    const nowMs = performance.now();
    const interval = isChasing ? 240 : 760;
    if (dist > 22 || nowMs - this.lastCrawlerAt < interval) return;
    this.lastCrawlerAt = nowMs;
    if (!this.ctx || !this.noiseBuffer) return;

    const now = this.ctx.currentTime;
    const bus = this.getBus();
    const vol = Math.max(0.02, Math.min(0.28, (22 - dist) / 22 * (isChasing ? 0.28 : 0.14)));

    const ns = this.ctx.createBufferSource();
    ns.buffer = this.noiseBuffer;
    const bp = this.ctx.createBiquadFilter();
    bp.type = 'bandpass';
    bp.frequency.setValueAtTime(isChasing ? 2900 : 2100, now);
    bp.Q.value = 2.4;
    const ng = this.ctx.createGain();
    ng.gain.setValueAtTime(vol, now);
    ng.gain.exponentialRampToValueAtTime(0.001, now + 0.08);
    ns.connect(bp);
    bp.connect(ng);
    ng.connect(bus);
    ns.start(now, Math.random() * 0.5, 0.09);
  }

  playHeavyStep(dist, isChasing) {
    const nowMs = performance.now();
    const interval = isChasing ? 440 : 820;
    if (dist > 24 || nowMs - this.lastHeavyStepAt < interval) return false;
    this.lastHeavyStepAt = nowMs;
    if (!this.ctx) return false;

    const now = this.ctx.currentTime;
    const bus = this.getBus();
    const vol = Math.max(0.04, Math.min(0.55, (24 - dist) / 24 * (isChasing ? 0.55 : 0.34)));

    const osc = this.ctx.createOscillator();
    const g = this.ctx.createGain();
    osc.type = 'sine';
    osc.frequency.setValueAtTime(64, now);
    osc.frequency.exponentialRampToValueAtTime(22, now + 0.24);
    g.gain.setValueAtTime(vol, now);
    g.gain.exponentialRampToValueAtTime(0.001, now + 0.26);
    osc.connect(g);
    g.connect(bus);
    osc.start(now);
    osc.stop(now + 0.28);
    return dist < 12;
  }

  playJumpscare() {
    this.ensureContext();
    const now = this.ctx.currentTime;
    [130, 187, 265, 410, 620].forEach((freq) => {
      const osc = this.ctx.createOscillator();
      const g = this.ctx.createGain();
      osc.type = 'sawtooth';
      osc.frequency.setValueAtTime(freq, now);
      osc.frequency.linearRampToValueAtTime(freq * 1.45, now + 0.38);
      g.gain.setValueAtTime(0.32, now);
      g.gain.exponentialRampToValueAtTime(0.001, now + 0.6);
      osc.connect(g);
      g.connect(this.getBus());
      osc.start(now);
      osc.stop(now + 0.62);
    });
  }

  dispose() {
    this.stopEmergencySiren();
    this.stopMic();
    for (const id of [...this.peerVoices.keys()]) {
      this.detachRemoteVoice(id);
    }
    this.mimicClips.forEach((c) => URL.revokeObjectURL(c.url));
    this.mimicClips = [];
    if (this.ctx) {
      this.ctx.close().catch(() => {});
      this.ctx = null;
    }
    this.masterGain = null;
    this.compressor = null;
    this.noiseBuffer = null;
    this.ambienceStarted = false;
  }
}
