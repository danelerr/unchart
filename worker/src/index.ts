/**
 * Unchart weather proxy. Keeps the CoinGecko key out of the app (a Worker secret) and caches
 * answers for a minute so every phone shares the same few upstream calls.
 *
 * CoinGecko API: https://docs.coingecko.com/reference/coins-markets · https://docs.coingecko.com/reference/search-data
 * Workers secrets: https://developers.cloudflare.com/workers/configuration/secrets/
 * Cache API: https://developers.cloudflare.com/workers/runtime-apis/cache/
 */

import { submitFreeze, type FreezeEnv } from "./freeze";
import { seekerIdentity } from "./seeker";

interface Env extends FreezeEnv {
	COINGECKO_KEY: string;
	MAINNET_RPC: string;
}

const COINGECKO = "https://pro-api.coingecko.com/api/v3";
const MAX_IDS = 10;
const CACHE_SECONDS = 60;
const SEARCH_CACHE_SECONDS = 600;
const MAX_RESULTS = 12;

type SearchCoin = { id: string; name: string; symbol: string; market_cap_rank: number | null; thumb: string | null };

/**
 * Any token CoinGecko lists, the long tail included, for the app's token picker. Same key and caching as /weather:
 * the key never leaves the Worker and popular queries are answered from the edge cache.
 */
async function search(url: URL, env: Env, ctx: ExecutionContext): Promise<Response> {
	const q = (url.searchParams.get("q") ?? "").trim().toLowerCase();
	if (!/^[\p{L}\p{N} .$_-]{1,40}$/u.test(q)) return json({ error: "q must be 1 to 40 letters or digits" }, 400);
	const cache = caches.default;
	const cacheKey = new Request(`https://unchart-weather.cache/search/v1?q=${encodeURIComponent(q)}`);
	const cached = await cache.match(cacheKey);
	if (cached) return cached;
	const upstream = await fetch(`${COINGECKO}/search?query=${encodeURIComponent(q)}`, {
		headers: { accept: "application/json", "x-cg-pro-api-key": env.COINGECKO_KEY },
	});
	if (!upstream.ok) return json({ error: "coingecko", status: upstream.status }, 502);
	const body = (await upstream.json()) as { coins?: SearchCoin[] };
	const response = json(
		{
			coins: (body.coins ?? []).slice(0, MAX_RESULTS).map((c) => ({
				id: c.id,
				symbol: c.symbol.toUpperCase(),
				name: c.name,
				rank: c.market_cap_rank,
				thumb: c.thumb?.startsWith("https://") ? c.thumb : null,
			})),
		},
		200,
		{ "cache-control": `public, max-age=${SEARCH_CACHE_SECONDS}` },
	);
	ctx.waitUntil(cache.put(cacheKey, response.clone()));
	return response;
}

type MarketRow = {
	id: string;
	symbol: string;
	name: string;
	current_price: number | null;
	price_change_percentage_1h_in_currency: number | null;
	price_change_percentage_24h_in_currency: number | null;
	price_change_percentage_7d_in_currency: number | null;
	last_updated: string | null;
	image: string | null;
	sparkline_in_7d?: { price: number[] } | null;
};

/** The last 7 days as 56 points between 0 and 1: the shape the app paints as its farthest ridge. */
function horizon(prices: number[] | undefined): number[] {
	if (!prices || prices.length < 8) return [];
	const points = 56;
	const out: number[] = [];
	for (let i = 0; i < points; i++) {
		const a = Math.floor((i * prices.length) / points), b = Math.max(a + 1, Math.floor(((i + 1) * prices.length) / points));
		const slice = prices.slice(a, b);
		out.push(slice.reduce((x, y) => x + y, 0) / slice.length);
	}
	const min = Math.min(...out), max = Math.max(...out);
	return out.map((v) => (max > min ? Math.round(((v - min) / (max - min)) * 1000) / 1000 : 0.5));
}

function json(body: unknown, status = 200, headers: Record<string, string> = {}): Response {
	return new Response(JSON.stringify(body), {
		status,
		// Public market data: the landing page reads it from the browser to place its sun.
		headers: { "content-type": "application/json; charset=utf-8", "access-control-allow-origin": "*", ...headers },
	});
}

export default {
	async fetch(request, env, ctx): Promise<Response> {
		const url = new URL(request.url);
		if (request.method === "POST" && url.pathname === "/freeze") return submitFreeze(request, env);
		if (request.method === "GET" && url.pathname === "/seeker") return seekerIdentity(url, env, ctx);
		if (request.method === "GET" && url.pathname === "/search") return search(url, env, ctx);
		if (request.method !== "GET" || url.pathname !== "/weather") {
			return json({ error: "not found" }, 404);
		}

		const ids = [...new Set((url.searchParams.get("ids") ?? "solana").split(","))]
			.map((id) => id.trim().toLowerCase())
			.filter((id) => /^[a-z0-9-]{1,64}$/.test(id))
			.slice(0, MAX_IDS)
			.sort();
		if (ids.length === 0) return json({ error: "ids must be CoinGecko coin ids" }, 400);

		const cache = caches.default;
		const cacheKey = new Request(`https://unchart-weather.cache/weather/v2?ids=${ids.join(",")}`);
		const cached = await cache.match(cacheKey);
		if (cached) return cached;

		const upstream = await fetch(
			`${COINGECKO}/coins/markets?vs_currency=usd&ids=${encodeURIComponent(ids.join(","))}&price_change_percentage=1h,24h,7d&sparkline=true`,
			{ headers: { accept: "application/json", "x-cg-pro-api-key": env.COINGECKO_KEY } },
		);
		if (!upstream.ok) return json({ error: "coingecko", status: upstream.status }, 502);

		const rows = (await upstream.json()) as MarketRow[];
		const response = json(
			{
				source: "CoinGecko",
				fetchedAt: new Date().toISOString(),
				coins: rows.map((r) => ({
					id: r.id,
					symbol: r.symbol,
					name: r.name,
					price: r.current_price,
					change1h: r.price_change_percentage_1h_in_currency,
					change24h: r.price_change_percentage_24h_in_currency,
					change7d: r.price_change_percentage_7d_in_currency,
					updatedAt: r.last_updated,
					image: r.image,
					horizon: horizon(r.sparkline_in_7d?.price),
				})),
			},
			200,
			{ "cache-control": `public, max-age=${CACHE_SECONDS}` },
		);
		ctx.waitUntil(cache.put(cacheKey, response.clone()));
		return response;
	},
} satisfies ExportedHandler<Env>;
