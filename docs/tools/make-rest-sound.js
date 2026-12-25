// Gera o som do fim do descanso: dois bipes de 880 Hz. Uso: node docs/tools/make-rest-sound.js
const fs = require('fs');
const path = require('path');

const RATE = 22050;
const FREQUENCY = 880;
const BEEP_MS = 180;
const GAP_MS = 120;
const FADE_MS = 10;
const VOLUME = 0.8;

const samplesIn = (ms) => Math.round((RATE * ms) / 1000);

// Entrada e saída suaves evitam o estalo nas pontas de cada bipe.
function beep() {
  const length = samplesIn(BEEP_MS);
  const fade = samplesIn(FADE_MS);
  return Array.from({ length }, (_, i) => {
    const envelope = Math.min(1, i / fade, (length - 1 - i) / fade);
    return Math.round(Math.sin((2 * Math.PI * FREQUENCY * i) / RATE) * envelope * VOLUME * 32767);
  });
}

const samples = [...beep(), ...new Array(samplesIn(GAP_MS)).fill(0), ...beep()];
const dataBytes = samples.length * 2;
const wav = Buffer.alloc(44 + dataBytes);
wav.write('RIFF', 0);
wav.writeUInt32LE(36 + dataBytes, 4);
wav.write('WAVE', 8);
wav.write('fmt ', 12);
wav.writeUInt32LE(16, 16);
wav.writeUInt16LE(1, 20); // PCM
wav.writeUInt16LE(1, 22); // mono
wav.writeUInt32LE(RATE, 24);
wav.writeUInt32LE(RATE * 2, 28);
wav.writeUInt16LE(2, 32);
wav.writeUInt16LE(16, 34);
wav.write('data', 36);
wav.writeUInt32LE(dataBytes, 40);
samples.forEach((sample, i) => wav.writeInt16LE(sample, 44 + i * 2));

const target = path.join(__dirname, '..', '..', 'app', 'src', 'main', 'res', 'raw', 'rest_end.wav');
fs.mkdirSync(path.dirname(target), { recursive: true });
fs.writeFileSync(target, wav);
console.log(`${target}: ${wav.length} bytes`);
