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

const buffer = Keypair.generate();
const bufferSize = 37 + so.length;
await sendAndConfirmTransaction(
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
);
console.log("buffer", buffer.publicKey.toBase58(), so.length, "bytes");

const CHUNK = 900;
const offsets: number[] = [];
for (let o = 0; o < so.length; o += CHUNK) offsets.push(o);
const write = (offset: number) =>
  sendAndConfirmTransaction(
    connection,
    new Transaction().add(
      fee,
      new TransactionInstruction({ // Write
        programId: LOADER,
        keys: [
          { pubkey: buffer.publicKey, isSigner: false, isWritable: true },
          { pubkey: payer.publicKey, isSigner: true, isWritable: false },
        ],
        data: Buffer.concat([u32(1), u32(offset), u64(Math.min(CHUNK, so.length - offset)), so.subarray(offset, offset + CHUNK)]),
      }),
    ),
    [payer],
  );
for (let i = 0; i < offsets.length; i += 8) {
  const batch = offsets.slice(i, i + 8);
  for (let tries = 0; ; tries++) {
    const results = await Promise.allSettled(batch.map(write));
    const failed = batch.filter((_, k) => results[k]!.status === "rejected");
    if (!failed.length) break;
    if (tries >= 4) throw new Error(`write failed at ${failed.join(",")}`);
    batch.splice(0, batch.length, ...failed);
  }
  process.stdout.write(`\rwritten ${Math.min(i + 8, offsets.length)}/${offsets.length}`);
}
console.log();

const [programData] = PublicKey.findProgramAddressSync([PROGRAM.toBuffer()], LOADER);
const sig = await sendAndConfirmTransaction(
  connection,
  new Transaction().add(
    fee,
    new TransactionInstruction({ // Upgrade: buffer lamports go back to the payer (spill)
      programId: LOADER,
      keys: [
        { pubkey: programData, isSigner: false, isWritable: true },
        { pubkey: PROGRAM, isSigner: false, isWritable: true },
        { pubkey: buffer.publicKey, isSigner: false, isWritable: true },
        { pubkey: payer.publicKey, isSigner: false, isWritable: true },
        { pubkey: SYSVAR_RENT_PUBKEY, isSigner: false, isWritable: false },
        { pubkey: SYSVAR_CLOCK_PUBKEY, isSigner: false, isWritable: false },
        { pubkey: payer.publicKey, isSigner: true, isWritable: false },
      ],
      data: u32(3),
    }),
  ),
  [payer],
);
console.log("upgraded", PROGRAM.toBase58(), sig);
