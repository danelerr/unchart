// Tests the sponsored freeze the way the app does it: build with the sponsor as fee payer, the owner signs,
// the Worker co-signs and sends. Also checks that the Worker refuses to sign anything else.
//   [UNCHART_WORKER=https://...] npx tsx test-sponsor.ts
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

const WORKER = process.env.UNCHART_WORKER || "https://unchart-weather.parmelia.workers.dev";
const PROGRAM = new PublicKey("26TfAEXkZYPgS4EsnbLyYVFLgmjGKr31WgqoN8TNWNwZ");
const SPONSOR = new PublicKey("GXJbJhESCE6ZxRtowqZnHhcvojPFjATbKHN1wnWPenpL");
const SIGN_MESSAGE = Buffer.from(
  "Unchart\n\nSign to paint your world.\nThis signature is the seed of your landscape. It moves no funds and approves nothing.",
);
const connection = new Connection("https://api.devnet.solana.com", "confirmed");

const pda = (seeds: Buffer[]) => PublicKey.findProgramAddressSync(seeds, PROGRAM)[0];
function freezeIx(owner: PublicKey, index: number) {
  const i = Buffer.alloc(4);
  i.writeUInt32LE(index);
  const coin = Buffer.from("solana");
  const data = Buffer.alloc(15 + coin.length);
  data.writeUInt8(0, 0);
  data.writeBigUInt64LE(57_390_000n, 1);
  data.writeInt32LE(-407, 9);
  data.writeUInt8(0, 13);
  data.writeUInt8(coin.length, 14);
  coin.copy(data, 15);
  return new TransactionInstruction({
    programId: PROGRAM,
    keys: [
      { pubkey: owner, isSigner: true, isWritable: false },
      { pubkey: SPONSOR, isSigner: true, isWritable: true },
      { pubkey: pda([Buffer.from("world"), owner.toBuffer()]), isSigner: false, isWritable: true },
      { pubkey: pda([Buffer.from("moment"), owner.toBuffer(), i]), isSigner: false, isWritable: true },
      { pubkey: SYSVAR_INSTRUCTIONS_PUBKEY, isSigner: false, isWritable: false },
      { pubkey: SystemProgram.programId, isSigner: false, isWritable: false },
    ],
    data,
  });
}

async function submit(tx: Transaction, owner: Keypair) {
  tx.feePayer = SPONSOR;
  tx.recentBlockhash = (await connection.getLatestBlockhash()).blockhash;
  tx.partialSign(owner);
  const res = await fetch(`${WORKER}/freeze`, {
    method: "POST",
    headers: { "content-type": "application/json" },
    body: JSON.stringify({ transaction: tx.serialize({ requireAllSignatures: false }).toString("base64") }),
  });
  return { status: res.status, body: (await res.json()) as { signature?: string; confirmed?: boolean; error?: string } };
}

const owner = Keypair.generate();
const proof = () => Ed25519Program.createInstructionWithPrivateKey({ privateKey: owner.secretKey, message: SIGN_MESSAGE });

const ok = await submit(new Transaction().add(proof(), freezeIx(owner.publicKey, 0)), owner);
console.log(`${ok.body.confirmed ? "ok  " : "FAIL"}  sponsored freeze from a wallet with 0 SOL: ${ok.status} ${ok.body.signature ?? ok.body.error}`);

const drain = await submit(
  new Transaction().add(proof(), freezeIx(owner.publicKey, 1), SystemProgram.transfer({ fromPubkey: SPONSOR, toPubkey: owner.publicKey, lamports: 100_000_000 })),
  owner,
);
console.log(`${drain.status === 400 ? "ok  " : "FAIL"}  extra transfer out of the sponsor: refused (${drain.body.error})`);

const noProof = await submit(new Transaction().add(freezeIx(owner.publicKey, 1)), owner);
console.log(`${noProof.status === 400 ? "ok  " : "FAIL"}  freeze without the signature proof: refused (${noProof.body.error})`);
