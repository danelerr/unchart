/**
 * Sponsored "freeze this moment". The app builds the transaction with Unchart's sponsor as fee payer and payer of
 * rent, the user's wallet signs it (Mobile Wallet Adapter signTransactions), and this endpoint adds the sponsor's
 * signature and sends it. So nobody needs SOL to freeze a moment.
 *
 * The sponsor only signs a legacy transaction whose instructions are exactly: one Ed25519 signature check, one
 * Unchart `freeze` with the sponsor as payer, and optionally Compute Budget. Nothing else can touch the sponsor.
 *
 * Transaction format: https://solana.com/docs/core/transactions
 * Ed25519 in Workers WebCrypto: https://developers.cloudflare.com/workers/runtime-apis/web-crypto/
 */

export interface FreezeEnv {
	SPONSOR_SECRET: string; // base64 of the 64-byte Solana secret key (seed + public key)
	SOLANA_RPC: string; // devnet RPC URL
}

const hex = (h: string) => Uint8Array.from(h.match(/../g)!.map((b) => parseInt(b, 16)));
const ED25519_PROGRAM = hex("037d46d67c93fbbe12f9428f838d40ff0570744927f48a64fcca704480000000");
const UNCHART_PROGRAM = hex("1041bbb156f851effe14cdee14cd8209d87edc1b20faf63095e45f219464f5a8");
const COMPUTE_BUDGET = hex("0306466fe5211732ffecadba72c39be7bc8ce5bbc5f7126b2c439b3a40000000");

const equal = (a: Uint8Array, b: Uint8Array) => a.length === b.length && a.every((x, i) => x === b[i]);
const b64 = (bytes: Uint8Array) => btoa(String.fromCharCode(...bytes));
const fromB64 = (s: string) => Uint8Array.from(atob(s), (c) => c.charCodeAt(0));
const b64url = (bytes: Uint8Array) => b64(bytes).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");

function compactU16(b: Uint8Array, offset: number): [number, number] {
	let value = 0;
	let shift = 0;
	let i = offset;
	for (;;) {
		const byte = b[i++];
		if (byte === undefined) throw new Error("truncated");
		value |= (byte & 0x7f) << shift;
		if ((byte & 0x80) === 0) return [value, i];
		shift += 7;
	}
}

type Parsed = { signatureCount: number; messageStart: number; keys: Uint8Array[]; instructions: { program: number; accounts: number[]; data: Uint8Array }[] };

function parse(tx: Uint8Array): Parsed {
	const [signatureCount, sigStart] = compactU16(tx, 0);
	const messageStart = sigStart + 64 * signatureCount;
	const m = tx.subarray(messageStart);
	if (m[0] === undefined || m[0] & 0x80) throw new Error("only legacy transactions");
	if (m[0] !== signatureCount) throw new Error("signature count mismatch");
	let [keyCount, p] = compactU16(m, 3);
	const keys: Uint8Array[] = [];
	for (let k = 0; k < keyCount; k++, p += 32) keys.push(m.subarray(p, p + 32));
	p += 32; // recent blockhash
	let ixCount: number;
	[ixCount, p] = compactU16(m, p);
	const instructions: Parsed["instructions"] = [];
	for (let n = 0; n < ixCount; n++) {
		const program = m[p++]!;
		let accountCount: number;
		[accountCount, p] = compactU16(m, p);
		const accounts = Array.from(m.subarray(p, p + accountCount));
		p += accountCount;
		let dataLength: number;
		[dataLength, p] = compactU16(m, p);
		instructions.push({ program, accounts, data: m.subarray(p, p + dataLength) });
		p += dataLength;
	}
	if (p !== m.length) throw new Error("trailing bytes");
	return { signatureCount, messageStart, keys, instructions };
}

/** Throws unless the transaction only does what the sponsor agreed to pay for. */
function check(parsed: Parsed, sponsor: Uint8Array) {
	if (parsed.signatureCount !== 2) throw new Error("expected the sponsor and the owner as signers");
	if (!equal(parsed.keys[0]!, sponsor)) throw new Error("the sponsor must be the fee payer");
	let proofs = 0;
	let freezes = 0;
	for (const ix of parsed.instructions) {
		const program = parsed.keys[ix.program];
		if (!program) throw new Error("bad program index");
		if (equal(program, ED25519_PROGRAM) && ix.accounts.length === 0) proofs++;
		else if (equal(program, COMPUTE_BUDGET) && ix.accounts.length === 0) continue;
		// Unchart's freeze, version 1 (price in micro-dollars) or 2 (price as f64, ids up to 64 bytes).
		else if (equal(program, UNCHART_PROGRAM) && (ix.data[0] === 0 || ix.data[0] === 1) && ix.accounts.length === 6 && ix.accounts[1] === 0 && !ix.accounts.slice(2).includes(0) && ix.accounts[0] !== 0) freezes++;
		else throw new Error("instruction not allowed");
	}
	if (proofs !== 1 || freezes !== 1) throw new Error("expected one signature proof and one freeze");
}

async function rpc(env: FreezeEnv, method: string, params: unknown[]) {
	const res = await fetch(env.SOLANA_RPC, {
		method: "POST",
		headers: { "content-type": "application/json" },
		body: JSON.stringify({ jsonrpc: "2.0", id: 1, method, params }),
	});
	const body = (await res.json()) as { result?: unknown; error?: { message: string; data?: { logs?: string[] } } };
	if (body.error) {
		const logs = body.error.data?.logs?.filter((l) => l.includes("Program log") || l.includes("failed")).join(" | ");
		throw new Error(logs ? `${body.error.message} · ${logs}` : body.error.message);
	}
	return body.result;
}

export async function submitFreeze(request: Request, env: FreezeEnv): Promise<Response> {
	const json = (body: unknown, status = 200) =>
		new Response(JSON.stringify(body), { status, headers: { "content-type": "application/json; charset=utf-8" } });
	try {
		const { transaction } = (await request.json()) as { transaction?: string };
		if (!transaction) return json({ error: "missing transaction" }, 400);
		const tx = fromB64(transaction);
		if (tx.length > 1232) return json({ error: "transaction too large" }, 400);

		const secret = fromB64(env.SPONSOR_SECRET);
		const sponsor = secret.subarray(32, 64);
		const parsed = parse(tx);
		check(parsed, sponsor);
		const ownerSignature = tx.subarray(1 + 64, 1 + 128);
		if (ownerSignature.every((b) => b === 0)) return json({ error: "the owner has not signed" }, 400);

		const key = await crypto.subtle.importKey(
			"jwk",
			{ kty: "OKP", crv: "Ed25519", d: b64url(secret.subarray(0, 32)), x: b64url(sponsor) },
			{ name: "Ed25519" },
			false,
			["sign"],
		);
		const message = tx.subarray(parsed.messageStart);
		const sponsorSignature = new Uint8Array(await crypto.subtle.sign("Ed25519", key, message));
		const signed = new Uint8Array(tx);
		signed.set(sponsorSignature, 1);

		const signature = (await rpc(env, "sendTransaction", [b64(signed), { encoding: "base64", preflightCommitment: "confirmed" }])) as string;
		for (let i = 0; i < 25; i++) {
			await new Promise((r) => setTimeout(r, 1000));
			const status = (await rpc(env, "getSignatureStatuses", [[signature]])) as { value: ({ confirmationStatus?: string; err: unknown } | null)[] };
			const s = status.value[0];
			if (s?.err) return json({ signature, confirmed: false, error: JSON.stringify(s.err) }, 422);
			if (s?.confirmationStatus === "confirmed" || s?.confirmationStatus === "finalized") return json({ signature, confirmed: true });
		}
		return json({ signature, confirmed: false });
	} catch (e) {
		return json({ error: String((e as Error).message ?? e) }, 400);
	}
}
