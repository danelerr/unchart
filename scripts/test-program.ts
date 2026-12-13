// End-to-end test of the Unchart program on devnet, including attempts to cheat.
//   UNCHART_PAYER_KEYPAIR=<devnet keypair file> [UNCHART_RPC=<devnet rpc>] npx tsx test-program.ts
import { createHash } from "node:crypto";
import { readFileSync } from "node:fs";
import {
  Connection,
  Ed25519Program,
  Keypair,
  PublicKey,
  SystemProgram,
  SYSVAR_INSTRUCTIONS_PUBKEY,
  Transaction,
  TransactionInstruction,
  sendAndConfirmTransaction,
} from "@solana/web3.js";

const PROGRAM = new PublicKey("26TfAEXkZYPgS4EsnbLyYVFLgmjGKr31WgqoN8TNWNwZ");
const SIGN_MESSAGE = Buffer.from(
  "Unchart\n\nSign to paint your world.\nThis signature is the seed of your landscape. It moves no funds and approves nothing.",
);
// Confirmations come from the public devnet websocket: some dedicated RPCs (Alchemy) do not serve signatureSubscribe.
const connection = new Connection(process.env.UNCHART_RPC || "https://api.devnet.solana.com", { commitment: "confirmed", wsEndpoint: "wss://api.devnet.solana.com" });
const payer = Keypair.fromSecretKey(Uint8Array.from(JSON.parse(readFileSync(process.env.UNCHART_PAYER_KEYPAIR!, "utf8"))));

const worldPda = (owner: PublicKey) => PublicKey.findProgramAddressSync([Buffer.from("world"), owner.toBuffer()], PROGRAM)[0];
const momentPda = (owner: PublicKey, index: number) => {
  const i = Buffer.alloc(4);
  i.writeUInt32LE(index);
  return PublicKey.findProgramAddressSync([Buffer.from("moment"), owner.toBuffer(), i], PROGRAM)[0];
};

function freezeIx(owner: PublicKey, index: number, coin = "solana", priceMicro = 57_390_000n, changeBps = -407, mood = 0, payerKey: PublicKey = owner) {
  const c = Buffer.from(coin);
  const data = Buffer.alloc(1 + 8 + 4 + 1 + 1 + c.length);
  data.writeUInt8(0, 0);
  data.writeBigUInt64LE(priceMicro, 1);
  data.writeInt32LE(changeBps, 9);
  data.writeUInt8(mood, 13);
  data.writeUInt8(c.length, 14);
  c.copy(data, 15);
  return new TransactionInstruction({
    programId: PROGRAM,
    keys: [
      { pubkey: owner, isSigner: true, isWritable: payerKey.equals(owner) },
      { pubkey: payerKey, isSigner: true, isWritable: true },
      { pubkey: worldPda(owner), isSigner: false, isWritable: true },
      { pubkey: momentPda(owner, index), isSigner: false, isWritable: true },
      { pubkey: SYSVAR_INSTRUCTIONS_PUBKEY, isSigner: false, isWritable: false },
      { pubkey: SystemProgram.programId, isSigner: false, isWritable: false },
    ],
    data,
  });
}

/** Version 2: the price as an f64, ids up to 64 bytes. */
function freezeV2Ix(owner: PublicKey, index: number, coin: string, price: number, changeBps = 1234, mood = 2) {
  const c = Buffer.from(coin);
  const data = Buffer.alloc(1 + 8 + 4 + 1 + 1 + c.length);
  data.writeUInt8(1, 0);
  data.writeDoubleLE(price, 1);
  data.writeInt32LE(changeBps, 9);
  data.writeUInt8(mood, 13);
  data.writeUInt8(c.length, 14);
  c.copy(data, 15);
  const ix = freezeIx(owner, index);
  return new TransactionInstruction({ programId: PROGRAM, keys: ix.keys, data });
}

const proofIx = (signer: Keypair, message = SIGN_MESSAGE) =>
  Ed25519Program.createInstructionWithPrivateKey({ privateKey: signer.secretKey, message });

async function send(signers: Keypair[], ...ixs: TransactionInstruction[]) {
  return sendAndConfirmTransaction(connection, new Transaction().add(...ixs), signers);
}

async function expectError(label: string, code: number, signers: Keypair[], ...ixs: TransactionInstruction[]) {
  try {
    await send(signers, ...ixs);
    console.log(`FAIL  ${label}: the transaction went through`);
    process.exitCode = 1;
  } catch (e) {
    const text = String((e as Error).message) + JSON.stringify((e as { logs?: string[] }).logs ?? []);
    const hex = `0x${code.toString(16)}`;
    const ok = text.includes(`custom program error: ${hex}`);
    console.log(`${ok ? "ok  " : "FAIL"}  ${label}: rejected${ok ? ` with error ${code}` : ` (${text.slice(0, 160)})`}`);
    if (!ok) process.exitCode = 1;
  }
}

const owner = Keypair.generate();
const stranger = Keypair.generate();
await send([payer], SystemProgram.transfer({ fromPubkey: payer.publicKey, toPubkey: owner.publicKey, lamports: 30_000_000 }));
console.log("owner", owner.publicKey.toBase58());

// 1. Honest freeze: world created with seed = SHA-256(signature).
const proof = proofIx(owner);
const signature = proof.data.subarray(48, 112);
const expectedSeed = createHash("sha256").update(signature).digest();
const tx1 = await send([owner], proof, freezeIx(owner.publicKey, 0));
const world = (await connection.getAccountInfo(worldPda(owner.publicKey)))!;
const seedOnChain = world.data.subarray(40, 72);
console.log(`${seedOnChain.equals(expectedSeed) ? "ok  " : "FAIL"}  first freeze proves the seed ${seedOnChain.subarray(0, 4).toString("hex")} · https://explorer.solana.com/tx/${tx1}?cluster=devnet`);

// 2. Second freeze adds moment #1 with the same seed.
const tx2 = await send([owner], proofIx(owner), freezeIx(owner.publicKey, 1, "seeker", 8_363n, -66, 1));
const moment1 = (await connection.getAccountInfo(momentPda(owner.publicKey, 1)))!;
const count = (await connection.getAccountInfo(worldPda(owner.publicKey)))!.data.readUInt32LE(72);
const coin = moment1.data.subarray(98, 98 + moment1.data[97]).toString();
console.log(`${count === 2 && coin === "seeker" && moment1.data[96] === 1 ? "ok  " : "FAIL"}  second freeze: moment #1 (${coin}, Clear), world has ${count} moments · https://explorer.solana.com/tx/${tx2}?cluster=devnet`);

// 2b. Version 2: a long-tail price keeps every digit, and a long CoinGecko id fits.
const tiny = 0.000000123456789;
const longId = "a-very-long-coingecko-id-for-a-long-tail-token-xyz"; // 50 bytes, over v1's 32
const tx2b = await send([owner], proofIx(owner), freezeV2Ix(owner.publicKey, 2, longId, tiny));
const moment2 = (await connection.getAccountInfo(momentPda(owner.publicKey, 2)))!;
const v2ok = moment2.data.subarray(0, 8).toString() === "unchmom2" && moment2.data.readDoubleLE(84) === tiny &&
  moment2.data.subarray(98, 98 + moment2.data[97]).toString() === longId;
console.log(`${v2ok ? "ok  " : "FAIL"}  v2 freeze keeps $${tiny} and a ${longId.length}-byte id · https://explorer.solana.com/tx/${tx2b}?cluster=devnet`);
await expectError("v2 with a negative price", 5, [owner], proofIx(owner), freezeV2Ix(owner.publicKey, 3, "solana", -1));
await expectError("v2 with an id over 64 bytes", 5, [owner], proofIx(owner), freezeV2Ix(owner.publicKey, 3, "x".repeat(65)));

// 3. Attempts to cheat.
await expectError("freeze with no signature proof", 2, [owner], freezeIx(owner.publicKey, 3));
await expectError("proof signed by another key", 3, [owner], proofIx(stranger), freezeIx(owner.publicKey, 3));
await expectError("proof over another message", 3, [owner], proofIx(owner, Buffer.from("Unchart\n\nsomething else")), freezeIx(owner.publicKey, 3));
await expectError("skipping to moment #5", 4, [owner], proofIx(owner), freezeIx(owner.publicKey, 5));
await expectError("bad mood value", 5, [owner], proofIx(owner), freezeIx(owner.publicKey, 3, "solana", 1n, 0, 9));

// 4. Sponsored: an owner with no SOL at all freezes a moment; the payer covers fees and rent.
const broke = Keypair.generate();
const tx3 = await send([payer, broke], proofIx(broke), freezeIx(broke.publicKey, 0, "solana", 57_390_000n, -407, 0, payer.publicKey));
const brokeBalance = await connection.getBalance(broke.publicKey);
const brokeWorld = await connection.getAccountInfo(worldPda(broke.publicKey));
console.log(`${brokeWorld && brokeBalance === 0 ? "ok  " : "FAIL"}  sponsored freeze: an owner with 0 SOL got a world · https://explorer.solana.com/tx/${tx3}?cluster=devnet`);
