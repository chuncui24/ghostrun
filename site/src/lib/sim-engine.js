/**
 * Pure physiological cadence & heart-rate simulation engine
 * mirroring core/src/main/kotlin/com/ghostrun/core/sim/HeartRateModel.kt
 * and SimulationConfig.kt.
 */

export const HEART_RATE_PROFILES = Object.freeze({
  STANDARD: Object.freeze({
    restingHrBpm: 68,
    baseSteadyHrBpm: 142,
    refSpeedMps: 2.5,
    refCadenceSpm: 160,
    speedGainBpmPerMps: 18,
    cadenceGainBpmPerSpm: 0.15,
    minActiveHrBpm: 105,
    maxHrBpm: 185,
    minOutputHrBpm: 45,
    tauRiseSeconds: 50,
    tauFallSeconds: 60,
    driftStartSeconds: 480,
    driftRateBpmPerSec: 0.004,
    maxDriftBpm: 12,
    rsaAmplitudeBpm: 1.5,
    rsaPeriodSeconds: 3.2,
    noiseSigmaBpm: 1.0,
    noiseTauSeconds: 1.2,
  }),
  LOW_FITNESS: Object.freeze({
    restingHrBpm: 80,
    baseSteadyHrBpm: 158,
    refSpeedMps: 2.5,
    refCadenceSpm: 160,
    speedGainBpmPerMps: 22,
    cadenceGainBpmPerSpm: 0.18,
    minActiveHrBpm: 115,
    maxHrBpm: 195,
    minOutputHrBpm: 50,
    tauRiseSeconds: 38,
    tauFallSeconds: 95,
    driftStartSeconds: 300,
    driftRateBpmPerSec: 0.007,
    maxDriftBpm: 16,
    rsaAmplitudeBpm: 1.8,
    rsaPeriodSeconds: 2.8,
    noiseSigmaBpm: 1.2,
    noiseTauSeconds: 1.2,
  }),
});

/**
 * Compute running speed in m/s from cadence (spm) and stride (m).
 * @param {number} cadenceSpm
 * @param {number} strideMeters
 * @returns {number}
 */
export function computeSpeedMps(cadenceSpm, strideMeters) {
  return (cadenceSpm / 60) * strideMeters;
}

/**
 * Format speed (m/s) as pace string M'SS"/km, handling 60s rollover.
 * @param {number} speedMps
 * @returns {string}
 */
export function formatPace(speedMps) {
  if (!Number.isFinite(speedMps) || speedMps <= 0) return "--'--\"/km";
  const totalSeconds = Math.round(1000 / speedMps);
  const minutes = Math.floor(totalSeconds / 60);
  const seconds = totalSeconds % 60;
  return `${minutes}'${String(seconds).padStart(2, '0')}"/km`;
}

/**
 * Compute steady-state target heart rate (bpm) clamped to [minActiveHrBpm, maxHrBpm].
 * @param {number} speedMps
 * @param {number} cadenceSpm
 * @param {typeof HEART_RATE_PROFILES.STANDARD} params
 * @returns {number}
 */
export function computeSteadyTargetHr(speedMps, cadenceSpm, params) {
  const raw =
    params.baseSteadyHrBpm +
    (speedMps - params.refSpeedMps) * params.speedGainBpmPerMps +
    (cadenceSpm - params.refCadenceSpm) * params.cadenceGainBpmPerSpm;
  return Math.min(params.maxHrBpm, Math.max(params.minActiveHrBpm, raw));
}

function createMulberry32(seed) {
  let state = seed >>> 0;
  return () => {
    state = (state + 0x6d2b79f5) | 0;
    let t = Math.imul(state ^ (state >>> 15), 1 | state);
    t = (t + Math.imul(t ^ (t >>> 7), 61 | t)) ^ t;
    return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
  };
}

function nextGaussian(rng) {
  const u1 = Math.max(1e-7, rng());
  const u2 = rng();
  return Math.sqrt(-2 * Math.log(u1)) * Math.cos(2 * Math.PI * u2);
}

/**
 * Simulate a 15-minute (default) physiological heart-rate curve:
 * rest -> run (inertia + cardiovascular drift) -> recovery.
 */
export function simulateHeartRateSeries({
  cadenceSpm = 172,
  strideMeters = 0.85,
  profileKey = 'STANDARD',
  jitterEnabled = true,
  restPreSeconds = 60,
  runSeconds = 660,
  recoverySeconds = 180,
  stepSeconds = 5,
  seed = 20261121,
} = {}) {
  const params = HEART_RATE_PROFILES[profileKey] ?? HEART_RATE_PROFILES.STANDARD;
  const speedMps = computeSpeedMps(cadenceSpm, strideMeters);
  const steadyTargetHr = computeSteadyTargetHr(speedMps, cadenceSpm, params);
  const totalSeconds = restPreSeconds + runSeconds + recoverySeconds;

  const rng = createMulberry32(seed);
  let coreHr = params.restingHrBpm;
  let drift = 0;
  let activeSeconds = 0;
  let ouNoise = 0;
  let peakHr = params.restingHrBpm;

  const points = [];
  const phi = Math.exp(-stepSeconds / params.noiseTauSeconds);
  const ouStd = params.noiseSigmaBpm * Math.sqrt(Math.max(0, 1 - phi * phi));

  for (let t = 0; t <= totalSeconds; t += stepSeconds) {
    let phase = 'rest';
    if (t > restPreSeconds && t <= restPreSeconds + runSeconds) {
      phase = 'run';
      activeSeconds += stepSeconds;
      const alphaRise = 1 - Math.exp(-stepSeconds / params.tauRiseSeconds);
      coreHr += (steadyTargetHr - coreHr) * alphaRise;
      if (activeSeconds > params.driftStartSeconds) {
        drift = Math.min(params.maxDriftBpm, drift + params.driftRateBpmPerSec * stepSeconds);
      }
    } else if (t > restPreSeconds + runSeconds) {
      phase = 'recovery';
      const alphaFall = 1 - Math.exp(-stepSeconds / params.tauFallSeconds);
      coreHr += (params.restingHrBpm - coreHr) * alphaFall;
      drift = Math.max(0, drift * (1 - alphaFall * 0.5));
    }

    let perturbation = 0;
    if (jitterEnabled) {
      ouNoise = phi * ouNoise + ouStd * nextGaussian(rng);
      const rsa = params.rsaAmplitudeBpm * Math.sin((2 * Math.PI * t) / params.rsaPeriodSeconds);
      perturbation = ouNoise + rsa;
    }

    const rawHr = coreHr + drift + perturbation;
    const hr = Math.round(Math.min(params.maxHrBpm, Math.max(params.minOutputHrBpm, rawHr)));
    if (hr > peakHr) peakHr = hr;

    points.push({
      t,
      hr,
      coreHr: Number(coreHr.toFixed(2)),
      drift: Number(drift.toFixed(2)),
      phase,
    });
  }

  const endRecoveryHr = points.length > 0 ? points[points.length - 1].hr : params.restingHrBpm;

  return {
    points,
    summary: {
      speedMps: Number(speedMps.toFixed(2)),
      paceText: formatPace(speedMps),
      restingHr: params.restingHrBpm,
      steadyTargetHr: Math.round(steadyTargetHr),
      peakHr,
      finalDrift: Number(drift.toFixed(1)),
      endRecoveryHr,
      tauRise: params.tauRiseSeconds,
      tauFall: params.tauFallSeconds,
      driftStartMin: Math.round(params.driftStartSeconds / 60),
    },
  };
}
