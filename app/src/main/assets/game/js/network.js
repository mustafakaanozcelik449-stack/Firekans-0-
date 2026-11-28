const PUBLIC_POOL_SLOTS = Array.from({ length: 12 }, (_, i) =>
  `FRK0-PUB-${String(i + 1).padStart(2, '0')}`
);

function loadPeerJsScript() {
  if (window.Peer) return Promise.resolve();
  return new Promise((resolve, reject) => {
    const s = document.createElement('script');
    s.src = 'https://cdn.jsdelivr.net/npm/peerjs@1.5.4/dist/peerjs.min.js';
    s.onload = () => resolve();
    s.onerror = () => {
      const fb = document.createElement('script');
      fb.src = 'https://unpkg.com/peerjs@1.5.4/dist/peerjs.min.js';
      fb.onload = () => resolve();
      fb.onerror = () => reject(new Error('PeerJS yüklenemedi. İnternet bağlantınızı kontrol edin.'));
    };
    document.head.appendChild(s);
  });
}

export class P2PNetworkManager {
  constructor(callbacks) {
    this.cb = callbacks; // { onStatus, onPacket, onRemoteStream, onPeerLeft }
    this.peer = null;
    this.role = 'SOLO';
    this.roomCode = '';
    this.phase = 'WAITING_LOBBY';
    this.connections = new Map(); // peerId -> DataConnection
    this.mediaCalls = new Map(); // peerId -> MediaConnection
    this.roster = new Map(); // peerId -> { id, name, isHost, alive, sanity, isSpeaking }
    this.localStream = null;
    this.destroyed = false;
  }

  setLocalStream(stream) {
    this.localStream = stream;
    if (!this.peer || !stream) return;
    for (const remoteId of this.connections.keys()) {
      this.callPeerAudio(remoteId);
    }
  }

  async start(config, localStream) {
    this.destroyed = false;
    this.localStream = localStream;
    this.playerName = config.playerName || 'Operatör';

    if (config.mode === 'OFFLINE') {
      this.role = 'SOLO';
      this.roomCode = 'YRL';
      this.phase = 'PLAYING';
      this.emitStatus(true, 'Çevrimdışı Karantina İstasyonu hazır.');
      return;
    }

    await loadPeerJsScript();
    if (this.destroyed) return;

    if (config.mode === 'CREATE_ROOM') {
      await this.hostRoom(`FRK0-${config.roomCode}`, config.roomCode);
    } else if (config.mode === 'JOIN_ROOM') {
      await this.joinRoom(`FRK0-${config.roomCode}`, config.roomCode);
    } else if (config.mode === 'QUICK_MATCH') {
      await this.quickMatch();
    }
  }

  async quickMatch() {
    this.emitStatus(false, 'Açık P2P kanalları taranıyor (01-12)...');
    const probePeer = new window.Peer(undefined, {
      config: { iceServers: [{ urls: 'stun:stun.l.google.com:19302' }] },
    });

    await new Promise((res, rej) => {
      probePeer.on('open', res);
      probePeer.on('error', rej);
    });

    let foundHostSlot = null;
    // Probe in batches of 4
    for (let i = 0; i < PUBLIC_POOL_SLOTS.length && !foundHostSlot && !this.destroyed; i += 4) {
      const batch = PUBLIC_POOL_SLOTS.slice(i, i + 4);
      this.emitStatus(false, `Açık P2P kanalları taranıyor (${i + 1}-${i + batch.length}/12)...`);
      foundHostSlot = await Promise.any(
        batch.map((slotId) => this.probeSlot(probePeer, slotId))
      ).catch(() => null);
    }

    probePeer.destroy();
    if (this.destroyed) return;

    if (foundHostSlot) {
      const shortCode = foundHostSlot.replace('FRK0-', '');
      this.emitStatus(false, `Açık oda bulundu (${shortCode}), bağlanılıyor...`);
      await this.joinRoom(foundHostSlot, shortCode);
    } else {
      // Become temporary public host on first available slot
      for (const slotId of PUBLIC_POOL_SLOTS) {
        if (this.destroyed) return;
        const shortCode = slotId.replace('FRK0-', '');
        try {
          await this.hostRoom(slotId, shortCode);
          return;
        } catch (_) {
          // Try next slot if taken in the meantime
        }
      }
      throw new Error('Uygun P2P kanalı bulunamadı.');
    }
  }

  probeSlot(probePeer, slotId) {
    return new Promise((resolve, reject) => {
      const conn = probePeer.connect(slotId, { reliable: true });
      const timer = setTimeout(() => {
        try { conn.close(); } catch (_) {}
        reject(new Error('timeout'));
      }, 1500);

      conn.on('open', () => {
        conn.send({ type: 'PROBE' });
      });
      conn.on('data', (data) => {
        if (data && data.type === 'PROBE_REPLY') {
          clearTimeout(timer);
          try { conn.close(); } catch (_) {}
          if (data.open && data.count < 4) {
            resolve(slotId);
          } else {
            reject(new Error('full'));
          }
        }
      });
      conn.on('error', () => {
        clearTimeout(timer);
        reject(new Error('err'));
      });
    });
  }

  hostRoom(peerId, displayCode) {
    return new Promise((resolve, reject) => {
      const p = new window.Peer(peerId, {
        config: {
          iceServers: [
            { urls: 'stun:stun.l.google.com:19302' },
            { urls: 'stun:stun1.l.google.com:19302' },
          ],
        },
      });

      p.on('open', (id) => {
        this.peer = p;
        this.role = 'HOST';
        this.roomCode = displayCode;
        this.phase = 'WAITING_LOBBY';
        this.roster.clear();
        this.roster.set(id, {
          id,
          name: this.playerName,
          isHost: true,
          alive: true,
          sanity: 100,
          isSpeaking: false,
        });
        this.attachCommonPeerHandlers(p);
        this.emitStatus(true, `Telefonunuz geçici Host (#${displayCode}) olarak hazır.`);
        resolve();
      });

      p.on('error', (err) => {
        if (!this.peer) {
          p.destroy();
          reject(err);
        } else {
          this.emitStatus(true, `Ağ uyarısı: ${err.type || 'Bağlantı'}`);
        }
      });
    });
  }

  joinRoom(targetHostId, displayCode) {
    return new Promise((resolve, reject) => {
      const p = new window.Peer(undefined, {
        config: {
          iceServers: [
            { urls: 'stun:stun.l.google.com:19302' },
            { urls: 'stun:stun1.l.google.com:19302' },
          ],
        },
      });

      p.on('open', (myId) => {
        this.peer = p;
        this.role = 'CLIENT';
        this.roomCode = displayCode;
        this.phase = 'WAITING_LOBBY';
        this.attachCommonPeerHandlers(p);

        const conn = p.connect(targetHostId, { reliable: true });
        const timeout = setTimeout(() => {
          reject(new Error(`#${displayCode} odasına ulaşılamadı.`));
        }, 7000);

        conn.on('open', () => {
          clearTimeout(timeout);
          this.connections.set(targetHostId, conn);
          this.setupConnection(conn);
          conn.send({ type: 'HELLO', name: this.playerName, id: myId });
          this.callPeerAudio(targetHostId);
          this.emitStatus(true, `#${displayCode} odasına bağlanıldı.`);
          resolve();
        });

        conn.on('error', () => {
          clearTimeout(timeout);
          reject(new Error('Host bağlantısı kurulamadı.'));
        });
      });

      p.on('error', () => {
        reject(new Error(`#${displayCode} odası bulunamadı veya kapalı.`));
      });
    });
  }

  attachCommonPeerHandlers(p) {
    p.on('connection', (conn) => {
      this.setupConnection(conn);
    });

    p.on('call', (call) => {
      call.answer(this.localStream || undefined);
      this.mediaCalls.set(call.peer, call);
      call.on('stream', (remoteStream) => {
        const entry = this.roster.get(call.peer);
        this.cb.onRemoteStream(call.peer, entry ? entry.name : 'Takım Arkadaşı', remoteStream);
      });
      call.on('close', () => {
        this.mediaCalls.delete(call.peer);
      });
    });
  }

  setupConnection(conn) {
    conn.on('data', (data) => {
      if (!data || !data.type) return;

      if (data.type === 'PROBE') {
        conn.send({
          type: 'PROBE_REPLY',
          open: this.role === 'HOST' && this.phase === 'WAITING_LOBBY',
          count: this.roster.size,
        });
        return;
      }

      if (this.role === 'HOST' && data.type === 'HELLO') {
        if (this.roster.size >= 4 || this.phase !== 'WAITING_LOBBY') {
          conn.send({ type: 'REJECT', reason: 'Oda dolu veya oyun başladı.' });
          return;
        }
        this.connections.set(conn.peer, conn);
        this.roster.set(conn.peer, {
          id: conn.peer,
          name: data.name || 'Operatör',
          isHost: false,
          alive: true,
          sanity: 100,
          isSpeaking: false,
        });
        this.broadcastRoster();
        this.callPeerAudio(conn.peer);
        this.emitStatus(true, `${data.name || 'Oyuncu'} odaya katıldı.`);
        return;
      }

      if (data.type === 'ROSTER') {
        this.roster.clear();
        data.players.forEach((pl) => {
          this.roster.set(pl.id, pl);
          if (pl.id !== this.peer.id && !this.mediaCalls.has(pl.id) && this.localStream) {
            this.callPeerAudio(pl.id);
          }
        });
        this.emitStatus(true, 'Ekip güncellendi.');
        return;
      }

      if (data.type === 'REJECT') {
        this.emitStatus(false, data.reason || 'Odaya girilemedi.');
        return;
      }

      this.cb.onPacket(conn.peer, data);
    });

    conn.on('close', () => {
      this.connections.delete(conn.peer);
      this.roster.delete(conn.peer);
      this.cb.onPeerLeft(conn.peer);
      if (this.role === 'HOST') {
        this.broadcastRoster();
      } else if (conn.peer.startsWith('FRK0-')) {
        this.emitStatus(false, 'Host telefon odadan ayrıldı.');
      }
    });
  }

  callPeerAudio(remoteId) {
    if (!this.peer || !this.localStream || remoteId === this.peer.id) return;
    if (this.mediaCalls.has(remoteId)) return;
    try {
      const call = this.peer.call(remoteId, this.localStream);
      this.mediaCalls.set(remoteId, call);
      call.on('stream', (remoteStream) => {
        const entry = this.roster.get(remoteId);
        this.cb.onRemoteStream(remoteId, entry ? entry.name : 'Takım Arkadaşı', remoteStream);
      });
    } catch (_) {}
  }

  broadcastRoster() {
    const players = Array.from(this.roster.values());
    this.broadcast({ type: 'ROSTER', players });
    this.emitStatus(true, `Host aktif • ${players.length}/4 oyuncu`);
  }

  broadcast(packet) {
    for (const conn of this.connections.values()) {
      if (conn.open) {
        try { conn.send(packet); } catch (_) {}
      }
    }
  }

  sendToHost(packet) {
    for (const conn of this.connections.values()) {
      if (conn.open) {
        try { conn.send(packet); } catch (_) {}
        break;
      }
    }
  }

  getMyId() {
    return this.peer ? this.peer.id : 'local';
  }

  emitStatus(connected, message) {
    const players = Array.from(this.roster.values());
    this.cb.onStatus({
      role: this.role,
      roomCode: this.roomCode,
      connected,
      message,
      phase: this.phase,
      players,
    });
  }

  destroy() {
    this.destroyed = true;
    for (const c of this.mediaCalls.values()) {
      try { c.close(); } catch (_) {}
    }
    this.mediaCalls.clear();
    for (const c of this.connections.values()) {
      try { c.close(); } catch (_) {}
    }
    this.connections.clear();
    this.roster.clear();
    if (this.peer) {
      try { this.peer.destroy(); } catch (_) {}
      this.peer = null;
    }
  }
}
