// Upgrades the deployed Unchart program in place (same address) with the upgradeable loader: buffer, write, upgrade.
// The last Solana CLI built for Windows (1.18) can't read SBPF v3, so this does by hand what `solana program deploy` does.
//   UNCHART_PAYER_KEYPAIR=<upgrade authority> [UNCHART_RPC=...] npx tsx upgrade-program.ts [path to .so]
// Loader instructions: https://docs.rs/solana-loader-v3-interface/latest/solana_loader_v3_interface/instruction/enum.UpgradeableLoaderInstruction.html
import { readFileSync } from "node:fs";
import {
  ComputeBudgetProgram,
  Connection,
  Keypair,
  PublicKey,
  SystemProgram,
  SYSVAR_CLOCK_PUBKEY,
  SYSVAR_RENT_PUBKEY,
  Transaction,
  TransactionInstruction,
  sendAndConfirmTransaction,
} from "@solana/web3.js";

const LOADER = new PublicKey("BPFLoaderUpgradeab1e11111111111111111111111");
const PROGRAM = new PublicKey("26TfAEXkZYPgS4EsnbLyYVFLgmjGKr31WgqoN8TNWNwZ");
const payer = Keypair.fromSecretKey(Uint8Array.from(JSON.parse(readFileSync(process.env.UNCHART_PAYER_KEYPAIR!, "utf8"))));
const so = readFileSync(process.argv[2] ?? "../program/target/deploy/unchart_moments.so");
const connection = new Connection(process.env.UNCHART_RPC || "https://api.devnet.solana.com", {
  commitment: "confirmed",
  wsEndpoint: "wss://api.devnet.solana.com",
});
const u32 = (n: number) => { const b = Buffer.alloc(4); b.writeUInt32LE(n); return b; };
const u64 = (n: number) => { const b = Buffer.alloc(8); b.writeBigUInt64LE(BigInt(n)); return b; };
const fee = ComputeBudgetProgram.setComputeUnitPrice({ microLamports: 10_000 });

// Retries an RPC call the public devnet endpoint rate-limited (HTTP 429) or dropped (connection reset, failed
// fetch), waiting longer each time.
async function patiently<T>(call: () => Promise<T>): Promise<T> {
  for (let tries = 0; ; tries++) {
    try {
      return await call();
    } catch (e) {
      const text = `${e} ${(e as { cause?: unknown }).cause ?? ""}`;
      if (tries >= 8 || !/429|fetch failed|ECONNRESET|ETIMEDOUT|socket hang up/.test(text)) throw e;
      await new Promise((r) => setTimeout(r, 2000 * (tries + 1)));
    }
  }
}

// A larger program needs a larger ProgramData account first: ExtendProgram (loader-v3 instruction 6), the payer
// covering the extra rent. Devnet rejects the newer ExtendProgramChecked (9) as invalid instruction data.
// https://github.com/anza-xyz/solana-sdk/blob/master/loader-v3-interface/src/instruction.rs
const [programDataAddress] = PublicKey.findProgramAddressSync([PROGRAM.toBuffer()], LOADER);
const capacity = (await patiently(() => connection.getAccountInfo(programDataAddress)))!.data.length - 45;
if (so.length > capacity) {
  // The loader extends by at least 10 KiB at a time.
  const extra = Math.max(10240, Math.ceil((so.length - capacity) / 1024) * 1024);
  const sig = await patiently(() => sendAndConfirmTransaction(connection, new Transaction().add(fee, new TransactionInstruction({
    programId: LOADER,
    keys: [
      { pubkey: programDataAddress, isSigner: false, isWritable: true },
      { pubkey: PROGRAM, isSigner: false, isWritable: true },
      { pubkey: SystemProgram.programId, isSigner: false, isWritable: false },
      { pubkey: payer.publicKey, isSigner: true, isWritable: true },
    ],
    data: Buffer.concat([u32(6), u32(extra)]),
  })), [payer]));
  console.log(`extended the program by ${extra} bytes (${capacity} -> ${capacity + extra})`, sig);
}

// The buffer: a new one, or UNCHART_BUFFER to resume one a failed run left (its authority is the payer).
const bufferSize = 37 + so.length;
let bufferKey: PublicKey;
if (process.env.UNCHART_BUFFER) {
  bufferKey = new PublicKey(process.env.UNCHART_BUFFER);
  const info = (await patiently(() => connection.getAccountInfo(bufferKey, { dataSlice: { offset: 0, length: 0 } })))!;
  if (info.owner.toBase58() !== LOADER.toBase58()) throw new Error("UNCHART_BUFFER is not a loader buffer");
} else {
  const buffer = Keypair.generate();
  bufferKey = buffer.publicKey;
  await patiently(async () => sendAndConfirmTransaction(
    connection,
    new Transaction().add(
      fee,
      SystemProgram.createAccount({
        fromPubkey: payer.publicKey,
        newAccountPubkey: buffer.publicKey,
        lamports: await connection.getMinimumBalanceForRentExemption(bufferSize),
        space: bufferSize,
        programId: LOADER,
      }),
      new TransactionInstruction({ // InitializeBuffer, authority = payer
        programId: LOADER,
        keys: [
          { pubkey: buffer.publicKey, isSigner: false, isWritable: true },
          { pubkey: payer.publicKey, isSigner: false, isWritable: false },
        ],
        data: u32(0),
      }),
    ),
    [payer, buffer],
  ));
}
console.log("buffer", bufferKey.toBase58(), so.length, "bytes");

// Like `solana program deploy`: send the chunks at a steady pace without waiting for each confirmation (the public
// devnet RPC rate-limits the polling that per-transaction confirmation does), then read the buffer once and resend
// only the chunks that aren't there yet.
const CHUNK = 900;
const PAUSE = Number(process.env.UNCHART_WRITE_PAUSE_MS ?? 150);
const sleep = (ms: number) => new Promise((r) => setTimeout(r, ms));
const offsets: number[] = [];
for (let o = 0; o < so.length; o += CHUNK) offsets.push(o);
const writeIx = (offset: number) => new TransactionInstruction({ // Write
  programId: LOADER,
  keys: [
    { pubkey: bufferKey, isSigner: false, isWritable: true },
    { pubkey: payer.publicKey, isSigner: true, isWritable: false },
  ],
  data: Buffer.concat([u32(1), u32(offset), u64(Math.min(CHUNK, so.length - offset)), so.subarray(offset, offset + CHUNK)]),
});
for (let round = 0; ; round++) {
  const written = (await patiently(() => connection.getAccountInfo(bufferKey)))!.data;
  const missing = offsets.filter((o) => {
    const end = Math.min(o + CHUNK, so.length);
    return !written.subarray(37 + o, 37 + end).equals(so.subarray(o, end));
  });
  console.log(`round ${round}: ${offsets.length - missing.length}/${offsets.length} chunks in the buffer`);
  if (!missing.length) break;
  if (round >= 8) throw new Error(`buffer incomplete; resume with UNCHART_BUFFER=${bufferKey.toBase58()}`);
  const { blockhash } = await patiently(() => connection.getLatestBlockhash());
  for (const offset of missing) {
    const tx = new Transaction({ feePayer: payer.publicKey, recentBlockhash: blockhash }).add(fee, writeIx(offset));
    tx.sign(payer);
    await patiently(() => connection.sendRawTransaction(tx.serialize(), { skipPreflight: true }));
    await sleep(PAUSE);
  }
  await sleep(12_000);
}

const [programData] = PublicKey.findProgramAddressSync([PROGRAM.toBuffer()], LOADER);
const sig = await patiently(() => sendAndConfirmTransaction(
  connection,
  new Transaction().add(
    fee,
    new TransactionInstruction({ // Upgrade: buffer lamports go back to the payer (spill)
      programId: LOADER,
      keys: [
        { pubkey: programData, isSigner: false, isWritable: true },
        { pubkey: PROGRAM, isSigner: false, isWritable: true },
        { pubkey: bufferKey, isSigner: false, isWritable: true },
        { pubkey: payer.publicKey, isSigner: false, isWritable: true },
        { pubkey: SYSVAR_RENT_PUBKEY, isSigner: false, isWritable: false },
        { pubkey: SYSVAR_CLOCK_PUBKEY, isSigner: false, isWritable: false },
        { pubkey: payer.publicKey, isSigner: true, isWritable: false },
      ],
      data: u32(3),
    }),
  ),
  [payer],
));
console.log("upgraded", PROGRAM.toBase58(), sig);
