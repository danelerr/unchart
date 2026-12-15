// End-to-end test of version 3 of `freeze` on devnet, through the real Worker: a throwaway owner signs messages only,
// and the sponsor is the only signer of the transaction. Also tries to cheat. Needs no keypair file.
//   [UNCHART_WORKER=https://unchart-weather.parmelia.workers.dev] npx tsx test-v3.ts
import { createHash } from "node:crypto";
import {
  Connection,
  Ed25519Program,
  Keypair,
  PublicKey,
  SystemProgram,
  SYSVAR_INSTRUCTIONS_PUBKEY,
  Transaction,
  TransactionInstruction,
} from "@solana/web3.js";

const PROGRAM = new PublicKey("26TfAEXkZYPgS4EsnbLyYVFLgmjGKr31WgqoN8TNWNwZ");
const SPONSOR = new PublicKey("GXJbJhESCE6ZxRtowqZnHhcvojPFjATbKHN1wnWPenpL");
const WORKER = process.env.UNCHART_WORKER || "https://unchart-weather.parmelia.workers.dev";
const SIGN_MESSAGE = Buffer.from(
  "Unchart\n\nSign to paint your world.\nThis signature is the seed of your landscape. It moves no funds and approves nothing.",
);
const MOODS = ["Foggy", "Clear", "Sunny"];
const connection = new Connection("https://api.devnet.solana.com", "confirmed");

const worldPda = (owner: PublicKey) => PublicKey.findProgramAddressSync([Buffer.from("world"), owner.toBuffer()], PROGRAM)[0];
const momentPda = (owner: PublicKey, index: number) => {
  const i = Buffer.alloc(4);
  i.writeUInt32LE(index);
  return PublicKey.findProgramAddressSync([Buffer.from("moment"), owner.toBuffer(), i], PROGRAM)[0];
};

function reading(coin: string, price: number, changeBps: number, mood: number) {
  const c = Buffer.from(coin);
  const d = Buffer.alloc(14 + c.length);
  d.writeDoubleLE(price, 0);
  d.writeInt32LE(changeBps, 8);
  d.writeUInt8(mood, 12);
  d.writeUInt8(c.length, 13);
  c.copy(d, 14);
  return d;
}

/** The program's moment_message, byte for byte. */
function momentMessage(index: number, data: Buffer) {
  const change = data.readInt32LE(8);
  const abs = Math.abs(change);
  const coin = data.subarray(14, 14 + data[13]!);
  const code = createHash("sha256").update(data).digest().subarray(0, 8).toString("hex");
  return Buffer.concat([
    Buffer.from(`Unchart\n\nKeep today on Solana devnet.\nDay ${index + 1}: `),
    coin,
    Buffer.from(` ${change < 0 ? "-" : "+"}${Math.floor(abs / 100)}.${String(abs % 100).padStart(2, "0")}% in 24 h, ${MOODS[data[12]!]}.\nFree. It moves no funds and approves nothing.\n\nCode ${code}`),
  ]);
}

async function tx(owner: PublicKey, index: number, data: Buffer, paint: TransactionInstruction, consent: TransactionInstruction) {
  const freeze = new TransactionInstruction({
    programId: PROGRAM,
    keys: [
      { pubkey: owner, isSigner: false, isWritable: false },
      { pubkey: SPONSOR, isSigner: true, isWritable: true },
      { pubkey: worldPda(owner), isSigner: false, isWritable: true },
      { pubkey: momentPda(owner, index), isSigner: false, isWritable: true },
      { pubkey: SYSVAR_INSTRUCTIONS_PUBKEY, isSigner: false, isWritable: false },
      { pubkey: SystemProgram.programId, isSigner: false, isWritable: false },
    ],
    data: Buffer.concat([Buffer.from([2]), data]),
  });
  const t = new Transaction({ feePayer: SPONSOR, recentBlockhash: (await connection.getLatestBlockhash()).blockhash }).add(paint, consent, freeze);
  return t.serialize({ requireAllSignatures: false, verifySignatures: false });
}

async function submit(bytes: Buffer) {
  const res = await fetch(`${WORKER}/freeze`, {
    method: "POST",
    headers: { "content-type": "application/json" },
    body: JSON.stringify({ transaction: bytes.toString("base64") }),
  });
  return (await res.json()) as { signature?: string; confirmed?: boolean; error?: string };
}

const proof = (signer: Keypair, message: Buffer) => Ed25519Program.createInstructionWithPrivateKey({ privateKey: signer.secretKey, message });

let failed = 0;
function expect(label: string, ok: boolean, detail: unknown) {
  console.log(`${ok ? "ok  " : "FAIL"}  ${label}`, ok ? "" : detail);
  if (!ok) failed++;
}

const owner = Keypair.generate();
const other = Keypair.generate();
const paint = proof(owner, SIGN_MESSAGE);
console.log("owner", owner.publicKey.toBase58());

// Day 1: registers the world.
const d0 = reading("solana", 123.45, 210, 2);
const m0 = momentMessage(0, d0);
const bytes0 = await tx(owner.publicKey, 0, d0, paint, proof(owner, m0));
console.log("transaction size", bytes0.length, "bytes");
const r0 = await submit(bytes0);
expect("day 1 kept with signed messages only", r0.confirmed === true, r0);

// Day 2 with day 1's consent: the message names day 1, so it must fail.
const d1 = reading("solana", 124.0, 250, 2);
const r1 = await submit(await tx(owner.publicKey, 1, d1, paint, proof(owner, m0)));
expect("replaying day 1's consent is refused", r1.confirmed !== true, r1);

// Consent for a different price than the one stored.
const r2 = await submit(await tx(owner.publicKey, 1, d1, paint, proof(owner, momentMessage(1, reading("solana", 999, 250, 2)))));
expect("consent for another price is refused", r2.confirmed !== true, r2);

// Someone else's signature on the right message.
const r3 = await submit(await tx(owner.publicKey, 1, d1, paint, proof(other, momentMessage(1, d1))));
expect("another wallet's consent is refused", r3.confirmed !== true, r3);

// Day 2, done right.
const r4 = await submit(await tx(owner.publicKey, 1, d1, paint, proof(owner, momentMessage(1, d1))));
expect("day 2 kept", r4.confirmed === true, r4);

const world = await connection.getAccountInfo(worldPda(owner.publicKey));
expect("world counts 2 days", world?.data.readUInt32LE(72) === 2, world?.data.readUInt32LE(72));
const day2 = await connection.getAccountInfo(momentPda(owner.publicKey, 1));
expect("day 2 stored as a version 2 moment with its price", day2?.data.subarray(0, 8).toString() === "unchmom2" && day2?.data.readDoubleLE(84) === 124.0, day2?.data.subarray(0, 8).toString());

console.log(failed ? `${failed} failed` : "all passed", r0.signature ? `\nhttps://explorer.solana.com/tx/${r0.signature}?cluster=devnet` : "");
process.exitCode = failed ? 1 : 0;
