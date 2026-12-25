#!/usr/bin/env node

/**
 * Smoke-test a small sample of iPMan's published live stream source URLs.
 * Never prints stream URLs because providers may use signed or credential-bearing links.
 */

const SNAPSHOT_URL =
  "https://raw.githubusercontent.com/remRADAR/iPMan/main/public/channels-snapshot.json";
const USER_AGENT =
  "Mozilla/5.0 (Linux; Android 13; Android TV) AppleWebKit/537.36 Chrome/120.0.0.0 Safari/537.36";
const TIMEOUT_MS = 10000;
const SAMPLE_SIZE = 12;

async function request(url, extraHeaders = {}) {
  return fetch(url, {
    redirect: "follow",
    signal: AbortSignal.timeout(TIMEOUT_MS),
    headers: {
      "User-Agent": USER_AGENT,
      Accept: "*/*",
      ...extraHeaders,
    },
  });
}

async function readSmallBody(response, maxBytes = 256 * 1024) {
  const reader = response.body?.getReader();
  if (!reader) return "";
  const chunks = [];
  let total = 0;
  try {
    while (total < maxBytes) {
      const { done, value } = await reader.read();
      if (done) break;
      const chunk = value.subarray(0, Math.min(value.length, maxBytes - total));
      chunks.push(chunk);
      total += chunk.length;
      if (total >= maxBytes) break;
    }
  } finally {
    await reader.cancel().catch(() => {});
  }
  const bytes = new Uint8Array(total);
  let offset = 0;
  for (const chunk of chunks) {
    bytes.set(chunk, offset);
    offset += chunk.length;
  }
  return new TextDecoder().decode(bytes);
}

async function probeHls(url) {
  const manifestResponse = await request(url);
  if (!manifestResponse.ok) {
    return { ok: false, reason: `manifest HTTP ${manifestResponse.status}` };
  }
  const manifest = await readSmallBody(manifestResponse);
  if (!manifest.startsWith("#EXTM3U")) {
    return { ok: false, reason: "response is not an HLS manifest" };
  }

  const lines = manifest.split(/\r?\n/).map((line) => line.trim()).filter(Boolean);
  let playlistUrl = manifestResponse.url || url;
  let mediaLines = lines;

  const variantIndex = lines.findIndex((line) => line.startsWith("#EXT-X-STREAM-INF"));
  if (variantIndex >= 0) {
    const variantPath = lines.slice(variantIndex + 1).find((line) => !line.startsWith("#"));
    if (!variantPath) return { ok: false, reason: "master manifest has no variant URI" };
    playlistUrl = new URL(variantPath, playlistUrl).toString();
    const variantResponse = await request(playlistUrl);
    if (!variantResponse.ok) {
      return { ok: false, reason: `variant HTTP ${variantResponse.status}` };
    }
    const variantText = await readSmallBody(variantResponse);
    if (!variantText.startsWith("#EXTM3U")) {
      return { ok: false, reason: "variant is not an HLS media playlist" };
    }
    mediaLines = variantText.split(/\r?\n/).map((line) => line.trim()).filter(Boolean);
    playlistUrl = variantResponse.url || playlistUrl;
  }

  const segmentIndex = mediaLines.findIndex((line) => line.startsWith("#EXTINF:"));
  const segmentPath = segmentIndex >= 0
    ? mediaLines.slice(segmentIndex + 1).find((line) => !line.startsWith("#"))
    : mediaLines.find((line) => !line.startsWith("#") && /\.(ts|m4s)(\?|$)/i.test(line));
  if (!segmentPath) {
    return { ok: false, reason: "media playlist has no segment URI" };
  }

  const segmentUrl = new URL(segmentPath, playlistUrl).toString();
  const segmentResponse = await request(segmentUrl, { Range: "bytes=0-1023" });
  if (!segmentResponse.ok && segmentResponse.status !== 206) {
    return { ok: false, reason: `first media segment HTTP ${segmentResponse.status}` };
  }
  await readSmallBody(segmentResponse, 1024);
  return { ok: true, reason: "manifest, variant and first media segment reachable" };
}

async function probeChannel(channel) {
  if (!channel?.url || !/^https?:\/\//i.test(channel.url)) {
    return { ok: false, reason: "unsupported or missing HTTP stream URL" };
  }
  try {
    if (/\.m3u8?(?:$|\?)/i.test(channel.url)) {
      return await probeHls(channel.url);
    }
    const response = await request(channel.url, { Range: "bytes=0-1023" });
    if (!response.ok && response.status !== 206) {
      return { ok: false, reason: `source HTTP ${response.status}` };
    }
    const body = await readSmallBody(response, 1024);
    if (body.trimStart().startsWith("<!doctype html") || body.trimStart().startsWith("<html")) {
      return { ok: false, reason: "source returned an HTML page, not media" };
    }
    return { ok: true, reason: "source endpoint reachable" };
  } catch (error) {
    return {
      ok: false,
      reason: error?.name === "TimeoutError" ? "source timed out" : "source request failed",
    };
  }
}

const response = await request(SNAPSHOT_URL);
if (!response.ok) throw new Error(`iPMan source snapshot HTTP ${response.status}`);
const snapshot = await response.json();
const channels = Array.isArray(snapshot.channels) ? snapshot.channels : [];
const verifiedIds = new Set(snapshot.verifiedLiveChannelIds || []);
const candidates = channels.filter((channel) => verifiedIds.has(channel.id) && /^https?:\/\//i.test(channel.url));
const sample = (candidates.length ? candidates : channels.filter((channel) => /^https?:\/\//i.test(channel.url)))
  .slice(0, SAMPLE_SIZE);

if (!sample.length) throw new Error("The iPMan source snapshot contained no HTTP stream candidates.");

const results = await Promise.all(sample.map(async (channel) => ({
  name: channel.name || "Unnamed channel",
  ...(await probeChannel(channel)),
})));

for (const result of results) {
  console.log(`${result.ok ? "PASS" : "FAIL"} | ${result.name} | ${result.reason}`);
}
const passed = results.filter((result) => result.ok).length;
console.log(`iPMan restream smoke test: ${passed}/${results.length} reachable source streams.`);
if (passed === 0) {
  throw new Error("No sampled iPMan source streams could be reached from this runner.");
}
