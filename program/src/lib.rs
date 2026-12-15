//! Unchart moments.
//!
//! A world in Unchart is painted from a seed: SHA-256 of the owner's Ed25519 signature over a fixed message.
//! This program checks that claim on chain and keeps the moments the owner freezes.
//!
//! `freeze` must come right after an instruction to Solana's native Ed25519 program that verifies the owner's
//! signature over [`SIGN_MESSAGE`]. The runtime checks the signature itself; this program checks that the
//! verified key is the owner, that the message is Unchart's, and derives the seed from the signature. The first
//! freeze creates the owner's World account with that seed; every freeze adds a Moment account with the market
//! reading that set the weather (coin, price, 24 h change, mood) and the time.
//!
//! The payer is a separate signer, so Unchart can sponsor fees and rent and nobody needs SOL to freeze a
//! moment. The owner can also pay for themselves by passing their own key as the payer.
//!
//! Three versions of `freeze`, all kept: the first stores the price in micro-dollars and coin ids up to 32 bytes;
//! the second ([`IX_FREEZE_V2`]) stores the price as the IEEE 754 double CoinGecko returned (so a long-tail token
//! at $0.00000012 keeps every digit) and coin ids up to 64 bytes. Its moments carry their own tag and size.
//!
//! The third ([`IX_FREEZE_V3`]) keeps version 2's moments but does not need the owner to sign the transaction:
//! the owner signs a text message instead ([`moment_message`]), checked by a second Ed25519 instruction. Wallets
//! simulate every transaction they sign on the network they are connected to, so a devnet transaction signed from
//! a wallet on mainnet looks broken and gets blocked; a message has nothing to simulate. The message names the
//! moment's number and a hash of its reading, so one signature keeps one moment, once.
//!
//! Ed25519 program: https://docs.anza.xyz/runtime/programs#ed25519-program

use solana_program::{
    account_info::{next_account_info, AccountInfo},
    clock::Clock,
    entrypoint::ProgramResult,
    hash::hashv,
    msg,
    program::invoke_signed,
    program_error::ProgramError,
    pubkey,
    pubkey::Pubkey,
    rent::Rent,
    system_instruction, system_program,
    sysvar::{
        instructions::{load_current_index_checked, load_instruction_at_checked},
        Sysvar,
    },
};

#[cfg(not(feature = "no-entrypoint"))]
solana_program::entrypoint!(process_instruction);

pub const ED25519_PROGRAM: Pubkey = pubkey!("Ed25519SigVerify111111111111111111111111111");

/// The message every wallet signs in the app. The seed of a world is SHA-256 of that signature.
pub const SIGN_MESSAGE: &[u8] =
    b"Unchart\n\nSign to paint your world.\nThis signature is the seed of your landscape. It moves no funds and approves nothing.";

pub const WORLD_SEED: &[u8] = b"world";
pub const MOMENT_SEED: &[u8] = b"moment";
const WORLD_TAG: &[u8; 8] = b"unchworl";
const MOMENT_TAG: &[u8; 8] = b"unchmomt";
const MOMENT_V2_TAG: &[u8; 8] = b"unchmom2";
pub const WORLD_LEN: usize = 8 + 32 + 32 + 4 + 1; // tag, owner, seed, moments, bump
pub const MOMENT_LEN: usize = 8 + 32 + 32 + 4 + 8 + 8 + 4 + 1 + 1 + MAX_COIN; // tag, owner, seed, index, ts, price, change, mood, coin
pub const MAX_COIN: usize = 32;
/// Version 2 moment: same fields, the price as an f64 and coin ids up to 64 bytes.
pub const MOMENT_V2_LEN: usize = 8 + 32 + 32 + 4 + 8 + 8 + 4 + 1 + 1 + MAX_COIN_V2;
pub const MAX_COIN_V2: usize = 64;

const IX_FREEZE: u8 = 0;
pub const IX_FREEZE_V2: u8 = 1;
pub const IX_FREEZE_V3: u8 = 2;

#[derive(Clone, Copy, PartialEq)]
enum Version {
    V1,
    V2,
    V3,
}

/// Names of the moods, in the order the app stores them (its `Mood` enum).
const MOODS: [&str; 3] = ["Foggy", "Clear", "Sunny"];

#[derive(Debug)]
#[repr(u32)]
pub enum UnchartError {
    NotSigner = 1,
    NoProof,
    BadProof,
    WrongAccount,
    BadData,
    SeedMismatch,
}
impl From<UnchartError> for ProgramError {
    fn from(e: UnchartError) -> Self {
        ProgramError::Custom(e as u32)
    }
}

pub fn process_instruction(program_id: &Pubkey, accounts: &[AccountInfo], data: &[u8]) -> ProgramResult {
    match data.split_first() {
        Some((&IX_FREEZE, rest)) => freeze(program_id, accounts, rest, Version::V1),
        Some((&IX_FREEZE_V2, rest)) => freeze(program_id, accounts, rest, Version::V2),
        Some((&IX_FREEZE_V3, rest)) => freeze(program_id, accounts, rest, Version::V3),
        _ => Err(UnchartError::BadData.into()),
    }
}

/// Market reading frozen with the moment. Data: price (8 bytes), change_bps i32, mood u8, coin_len u8, coin.
/// The price is a u64 in micro-dollars in version 1, and the f64 CoinGecko returned in version 2.
struct Reading<'a> {
    price: [u8; 8],
    change_bps: i32,
    mood: u8,
    coin: &'a [u8],
}

fn parse_reading(data: &[u8], v2: bool) -> Result<Reading<'_>, ProgramError> {
    if data.len() < 14 {
        return Err(UnchartError::BadData.into());
    }
    let price: [u8; 8] = data[0..8].try_into().unwrap();
    let change_bps = i32::from_le_bytes(data[8..12].try_into().unwrap());
    let mood = data[12];
    let coin_len = data[13] as usize;
    let max_coin = if v2 { MAX_COIN_V2 } else { MAX_COIN };
    if mood > 2 || coin_len == 0 || coin_len > max_coin || data.len() != 14 + coin_len {
        return Err(UnchartError::BadData.into());
    }
    if v2 {
        // A price is a finite, non-negative f64: sign bit clear and exponent not all ones (no NaN or infinity).
        // Checked on the bits, so the program needs no floating-point code.
        let bits = u64::from_le_bytes(price);
        if bits >> 63 != 0 || (bits >> 52) & 0x7ff == 0x7ff {
            return Err(UnchartError::BadData.into());
        }
    }
    Ok(Reading { price, change_bps, mood, coin: &data[14..] })
}

/// The text the owner signs to keep a moment with version 3. Wallets show it as is. The last line is the first
/// 8 bytes of SHA-256 of the instruction's reading (price included), so the signature covers every stored byte;
/// the day's number ties it to one moment.
pub fn moment_message(index: u32, reading_data: &[u8], coin: &[u8], change_bps: i32, mood: u8) -> Vec<u8> {
    let sign = if change_bps < 0 { "-" } else { "+" };
    let abs = change_bps.unsigned_abs();
    let mood = MOODS.get(mood as usize).copied().unwrap_or("?");
    let code = hex(&hashv(&[reading_data]).to_bytes()[..8]);
    let mut m = Vec::with_capacity(200);
    m.extend_from_slice(b"Unchart\n\nKeep today on Solana devnet.\nDay ");
    m.extend_from_slice(format!("{}: ", index as u64 + 1).as_bytes());
    m.extend_from_slice(coin);
    m.extend_from_slice(format!(" {}{}.{:02}% in 24 h, {}.", sign, abs / 100, abs % 100, mood).as_bytes());
    m.extend_from_slice(b"\nFree. It moves no funds and approves nothing.\n\nCode ");
    m.extend_from_slice(code.as_bytes());
    m
}

/// Reads the Ed25519 verify instruction `back` places before this one and returns the verified signature.
/// It must hold one signature whose key is `owner` and whose message is `expected`, with all the data inside
/// that same instruction (instruction index u16::MAX), so nothing can point elsewhere.
fn verified_signature(instructions: &AccountInfo, owner: &Pubkey, back: u16, expected: &[u8]) -> Result<[u8; 64], ProgramError> {
    let current = load_current_index_checked(instructions)?;
    if current < back {
        return Err(UnchartError::NoProof.into());
    }
    let proof = load_instruction_at_checked((current - back) as usize, instructions)?;
    if proof.program_id != ED25519_PROGRAM {
        return Err(UnchartError::NoProof.into());
    }
    let d = &proof.data;
    if d.len() < 16 || d[0] != 1 {
        return Err(UnchartError::BadProof.into());
    }
    let u16_at = |i: usize| u16::from_le_bytes([d[i], d[i + 1]]) as usize;
    let (sig_off, sig_ix, key_off, key_ix, msg_off, msg_len, msg_ix) =
        (u16_at(2), u16_at(4), u16_at(6), u16_at(8), u16_at(10), u16_at(12), u16_at(14));
    let this = u16::MAX as usize;
    if sig_ix != this || key_ix != this || msg_ix != this {
        return Err(UnchartError::BadProof.into());
    }
    let key = d.get(key_off..key_off + 32).ok_or(UnchartError::BadProof)?;
    let signature = d.get(sig_off..sig_off + 64).ok_or(UnchartError::BadProof)?;
    let message = d.get(msg_off..msg_off + msg_len).ok_or(UnchartError::BadProof)?;
    if key != owner.as_ref() || message != expected {
        return Err(UnchartError::BadProof.into());
    }
    Ok(signature.try_into().unwrap())
}

/// Accounts: owner (signer, except in version 3), payer (signer, writable), world PDA, moment PDA, instructions
/// sysvar, system program. Version 3 takes the paint proof two instructions back and the moment proof right before.
fn freeze(program_id: &Pubkey, accounts: &[AccountInfo], data: &[u8], version: Version) -> ProgramResult {
    let it = &mut accounts.iter();
    let owner = next_account_info(it)?;
    let payer = next_account_info(it)?;
    let world = next_account_info(it)?;
    let moment = next_account_info(it)?;
    let instructions = next_account_info(it)?;
    let system = next_account_info(it)?;
    if (version != Version::V3 && !owner.is_signer) || !payer.is_signer {
        return Err(UnchartError::NotSigner.into());
    }
    if *system.key != system_program::ID {
        return Err(UnchartError::WrongAccount.into());
    }
    let v2 = version != Version::V1;
    let reading = parse_reading(data, v2)?;

    let paint_back = if version == Version::V3 { 2 } else { 1 };
    let signature = verified_signature(instructions, owner.key, paint_back, SIGN_MESSAGE)?;
    let seed = hashv(&[&signature]).to_bytes();

    let (world_key, world_bump) = Pubkey::find_program_address(&[WORLD_SEED, owner.key.as_ref()], program_id);
    if *world.key != world_key {
        return Err(UnchartError::WrongAccount.into());
    }
    let rent = Rent::get()?;

    // First freeze: create the World with the proven seed. Later ones must prove the same seed.
    let index = if world.data_is_empty() {
        invoke_signed(
            &system_instruction::create_account(payer.key, world.key, rent.minimum_balance(WORLD_LEN), WORLD_LEN as u64, program_id),
            &[payer.clone(), world.clone(), system.clone()],
            &[&[WORLD_SEED, owner.key.as_ref(), &[world_bump]]],
        )?;
        let mut w = world.try_borrow_mut_data()?;
        w[0..8].copy_from_slice(WORLD_TAG);
        w[8..40].copy_from_slice(owner.key.as_ref());
        w[40..72].copy_from_slice(&seed);
        w[72..76].copy_from_slice(&0u32.to_le_bytes());
        w[76] = world_bump;
        msg!("unchart world {}", hex(&seed[..8]));
        0u32
    } else {
        if world.owner != program_id {
            return Err(UnchartError::WrongAccount.into());
        }
        let w = world.try_borrow_data()?;
        if w.len() != WORLD_LEN || &w[0..8] != WORLD_TAG || &w[8..40] != owner.key.as_ref() {
            return Err(UnchartError::WrongAccount.into());
        }
        if w[40..72] != seed {
            return Err(UnchartError::SeedMismatch.into());
        }
        u32::from_le_bytes(w[72..76].try_into().unwrap())
    };

    if version == Version::V3 {
        let expected = moment_message(index, data, reading.coin, reading.change_bps, reading.mood);
        verified_signature(instructions, owner.key, 1, &expected)?;
    }

    let index_bytes = index.to_le_bytes();
    let (moment_key, moment_bump) =
        Pubkey::find_program_address(&[MOMENT_SEED, owner.key.as_ref(), &index_bytes], program_id);
    if *moment.key != moment_key {
        return Err(UnchartError::WrongAccount.into());
    }
    let moment_len = if v2 { MOMENT_V2_LEN } else { MOMENT_LEN };
    invoke_signed(
        &system_instruction::create_account(payer.key, moment.key, rent.minimum_balance(moment_len), moment_len as u64, program_id),
        &[payer.clone(), moment.clone(), system.clone()],
        &[&[MOMENT_SEED, owner.key.as_ref(), &index_bytes, &[moment_bump]]],
    )?;
    let now = Clock::get()?.unix_timestamp;
    {
        let mut m = moment.try_borrow_mut_data()?;
        m[0..8].copy_from_slice(if v2 { MOMENT_V2_TAG } else { MOMENT_TAG });
        m[8..40].copy_from_slice(owner.key.as_ref());
        m[40..72].copy_from_slice(&seed);
        m[72..76].copy_from_slice(&index_bytes);
        m[76..84].copy_from_slice(&now.to_le_bytes());
        m[84..92].copy_from_slice(&reading.price);
        m[92..96].copy_from_slice(&reading.change_bps.to_le_bytes());
        m[96] = reading.mood;
        m[97] = reading.coin.len() as u8;
        m[98..98 + reading.coin.len()].copy_from_slice(reading.coin);
    }
    {
        let mut w = world.try_borrow_mut_data()?;
        w[72..76].copy_from_slice(&(index + 1).to_le_bytes());
    }
    // The price's 8 bytes as an integer: micro-dollars in version 1, the f64's bits in version 2 (the tag says which).
    msg!(
        "unchart moment {} seed {} coin {} price {} change_bps {} mood {}",
        index,
        hex(&seed[..8]),
        core::str::from_utf8(reading.coin).unwrap_or("?"),
        u64::from_le_bytes(reading.price),
        reading.change_bps,
        reading.mood
    );
    Ok(())
}

fn hex(bytes: &[u8]) -> String {
    bytes.iter().map(|b| format!("{:02x}", b)).collect()
}

#[cfg(test)]
mod tests {
    use super::*;

    fn reading(price: f64, change_bps: i32, mood: u8, coin: &[u8]) -> Vec<u8> {
        let mut d = price.to_le_bytes().to_vec();
        d.extend_from_slice(&change_bps.to_le_bytes());
        d.push(mood);
        d.push(coin.len() as u8);
        d.extend_from_slice(coin);
        d
    }

    /// The same vectors are checked in the app (FreezeMessageTest), so both build the same bytes.
    #[test]
    fn moment_message_vectors() {
        let up = reading(123.45, 210, 2, b"solana");
        let text = String::from_utf8(moment_message(2, &up, b"solana", 210, 2)).unwrap();
        println!("{text:?}");
        assert_eq!(text, "Unchart\n\nKeep today on Solana devnet.\nDay 3: solana +2.10% in 24 h, Sunny.\nFree. It moves no funds and approves nothing.\n\nCode 9dfbcc8c40de8ca9");
        let down = reading(0.00000012, -35, 0, b"monad");
        let text = String::from_utf8(moment_message(0, &down, b"monad", -35, 0)).unwrap();
        println!("{text:?}");
        assert!(text.contains("Day 1: monad -0.35% in 24 h, Foggy.") && text.ends_with("Code d8402744bcb7121e"));
    }
}
