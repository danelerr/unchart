/**
 * Seeker identity for a wallet: its primary .skr name and its Seeker Genesis Token, read from mainnet with
 * Solana Mobile's own libraries. The app signs its painting with the name, and Genesis holders get a gold rim
 * on their sun.
 *
 * https://github.com/solana-mobile/skr-js
 */
import { getPrimarySkrDomain } from "@solana-mobile/skr-domain";
import { getSeekerGenesisTokens } from "@solana-mobile/skr-genesis-token";
import { address, createSolanaRpc } from "@solana/kit";

const CACHE_SECONDS = 3600;

export async function seekerIdentity(url: URL, env: { MAINNET_RPC: string }, ctx: ExecutionContext): Promise<Response> {
	const owner = url.searchParams.get("owner") ?? "";
	if (!/^[1-9A-HJ-NP-Za-km-z]{32,44}$/.test(owner)) {
		return Response.json({ error: "owner must be a base58 address" }, { status: 400 });
	}
	const cache = caches.default;
	const cacheKey = new Request(`https://unchart-weather.cache/seeker/v2?owner=${owner}`);
	const cached = await cache.match(cacheKey);
	if (cached) return cached;

	// Mainnet RPC with its own key: the public endpoint refuses requests from Cloudflare.
	const rpc = createSolanaRpc(env.MAINNET_RPC);
	const wallet = address(owner);
	let domain: string | null;
	let tokens: Awaited<ReturnType<typeof getSeekerGenesisTokens>>;
	try {
		[domain, tokens] = await Promise.all([getPrimarySkrDomain(rpc, wallet), getSeekerGenesisTokens(rpc, wallet)]);
	} catch (e) {
		// Don't cache failures: the next request tries again.
		return Response.json({ error: String((e as Error).message ?? e) }, { status: 502 });
	}
	const genesis = tokens[0] ? { memberNumber: Number(tokens[0].memberNumber), mint: tokens[0].mint } : null;
	const response = Response.json(
		{ owner, domain, genesis },
		{ headers: { "cache-control": `public, max-age=${CACHE_SECONDS}` } },
	);
	ctx.waitUntil(cache.put(cacheKey, response.clone()));
	return response;
}
