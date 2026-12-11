/**
 * Unchart weather proxy. Keeps the CoinGecko key out of the app (a Worker secret) and caches
 * answers for a minute so every phone shares the same few upstream calls.
 *
 * CoinGecko API: https://docs.coingecko.com/reference/coins-markets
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

type MarketRow = {
	id: string;
	symbol: string;
	name: string;
	current_price: number | null;
	price_change_percentage_1h_in_currency: number | null;
	price_change_percentage_24h_in_currency: number | null;
	price_change_percentage_7d_in_currency: number | null;
	last_updated: string | null;
};

function json(body: unknown, status = 200, headers: Record<string, string> = {}): Response {
	return new Response(JSON.stringify(body), {
		status,
		// Public market data: the landing page reads it from the browser to place its sun.
		headers: { "content-type": "application/json; charset=utf-8", "access-control-allow-origin": "*", ...headers },
	});
}

/**
 * Hourly prices of the last eight days, for the app's week replay (eight so its first hour already has a 24 h change).
 * CoinGecko returns hourly points for 2 to 90 days: https://docs.coingecko.com/reference/coins-id-market-chart
 * An hour moves slowly, so answers are cached for ten minutes.
 */
async function history(url: URL, env: Env, ctx: ExecutionContext): Promise<Response> {
	const id = (url.searchParams.get("id") ?? "solana").trim().toLowerCase();
	if (!/^[a-z0-9-]{1,64}$/.test(id)) return json({ error: "id must be a CoinGecko coin id" }, 400);

	const cache = caches.default;
	const cacheKey = new Request(`https://unchart-weather.cache/history?id=${id}`);
	const cached = await cache.match(cacheKey);
	if (cached) return cached;

	const upstream = await fetch(`${COINGECKO}/coins/${id}/market_chart?vs_currency=usd&days=8`, {
		headers: { accept: "application/json", "x-cg-pro-api-key": env.COINGECKO_KEY },
	});
	if (!upstream.ok) return json({ error: "coingecko", status: upstream.status }, 502);

	const { prices } = (await upstream.json()) as { prices: [number, number][] };
	const response = json({ source: "CoinGecko", id, prices }, 200, { "cache-control": "public, max-age=600" });
	ctx.waitUntil(cache.put(cacheKey, response.clone()));
	return response;
}

export default {
	async fetch(request, env, ctx): Promise<Response> {
		const url = new URL(request.url);
		if (request.method === "POST" && url.pathname === "/freeze") return submitFreeze(request, env);
		if (request.method === "GET" && url.pathname === "/seeker") return seekerIdentity(url, env, ctx);
		if (request.method === "GET" && url.pathname === "/history") return history(url, env, ctx);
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
		const cacheKey = new Request(`https://unchart-weather.cache/weather?ids=${ids.join(",")}`);
		const cached = await cache.match(cacheKey);
		if (cached) return cached;

		const upstream = await fetch(
			`${COINGECKO}/coins/markets?vs_currency=usd&ids=${encodeURIComponent(ids.join(","))}&price_change_percentage=1h,24h,7d`,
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
				})),
			},
			200,
			{ "cache-control": `public, max-age=${CACHE_SECONDS}` },
		);
		ctx.waitUntil(cache.put(cacheKey, response.clone()));
		return response;
	},
} satisfies ExportedHandler<Env>;
