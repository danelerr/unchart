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
pub const WORLD_LEN: usize = 8 + 32 + 32 + 4 + 1; // tag, owner, seed, moments, bump
pub const MOMENT_LEN: usize = 8 + 32 + 32 + 4 + 8 + 8 + 4 + 1 + 1 + MAX_COIN; // tag, owner, seed, index, ts, price, change, mood, coin
pub const MAX_COIN: usize = 32;

const IX_FREEZE: u8 = 0;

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
        Some((&IX_FREEZE, rest)) => freeze(program_id, accounts, rest),
        _ => Err(UnchartError::BadData.into()),
    }
}

/// Market reading frozen with the moment. Data: price_micro u64, change_bps i32, mood u8, coin_len u8, coin.
struct Reading<'a> {
    price_micro: u64,
    change_bps: i32,
    mood: u8,
    coin: &'a [u8],
}

fn parse_reading(data: &[u8]) -> Result<Reading<'_>, ProgramError> {
    if data.len() < 14 {
        return Err(UnchartError::BadData.into());
    }
    let price_micro = u64::from_le_bytes(data[0..8].try_into().unwrap());
    let change_bps = i32::from_le_bytes(data[8..12].try_into().unwrap());
    let mood = data[12];
    let coin_len = data[13] as usize;
    if mood > 2 || coin_len == 0 || coin_len > MAX_COIN || data.len() != 14 + coin_len {
        return Err(UnchartError::BadData.into());
    }
    Ok(Reading { price_micro, change_bps, mood, coin: &data[14..] })
}

/// Reads the Ed25519 verify instruction right before this one and returns the verified signature.
/// It must hold one signature whose key is `owner` and whose message is [`SIGN_MESSAGE`], with all the
/// data inside that same instruction (instruction index u16::MAX), so nothing can point elsewhere.
fn verified_signature(instructions: &AccountInfo, owner: &Pubkey) -> Result<[u8; 64], ProgramError> {
    let current = load_current_index_checked(instructions)?;
    if current == 0 {
        return Err(UnchartError::NoProof.into());
    }
    let proof = load_instruction_at_checked(current as usize - 1, instructions)?;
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
    if key != owner.as_ref() || message != SIGN_MESSAGE {
        return Err(UnchartError::BadProof.into());
    }
    Ok(signature.try_into().unwrap())
}

/// Accounts: owner (signer), payer (signer, writable), world PDA, moment PDA, instructions sysvar, system program.
fn freeze(program_id: &Pubkey, accounts: &[AccountInfo], data: &[u8]) -> ProgramResult {
    let it = &mut accounts.iter();
    let owner = next_account_info(it)?;
    let payer = next_account_info(it)?;
    let world = next_account_info(it)?;
    let moment = next_account_info(it)?;
    let instructions = next_account_info(it)?;
    let system = next_account_info(it)?;
    if !owner.is_signer || !payer.is_signer {
        return Err(UnchartError::NotSigner.into());
    }
    if *system.key != system_program::ID {
        return Err(UnchartError::WrongAccount.into());
    }
    let reading = parse_reading(data)?;

    let signature = verified_signature(instructions, owner.key)?;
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

    let index_bytes = index.to_le_bytes();
    let (moment_key, moment_bump) =
        Pubkey::find_program_address(&[MOMENT_SEED, owner.key.as_ref(), &index_bytes], program_id);
    if *moment.key != moment_key {
        return Err(UnchartError::WrongAccount.into());
    }
    invoke_signed(
        &system_instruction::create_account(payer.key, moment.key, rent.minimum_balance(MOMENT_LEN), MOMENT_LEN as u64, program_id),
        &[payer.clone(), moment.clone(), system.clone()],
        &[&[MOMENT_SEED, owner.key.as_ref(), &index_bytes, &[moment_bump]]],
    )?;
    let now = Clock::get()?.unix_timestamp;
    {
        let mut m = moment.try_borrow_mut_data()?;
        m[0..8].copy_from_slice(MOMENT_TAG);
        m[8..40].copy_from_slice(owner.key.as_ref());
        m[40..72].copy_from_slice(&seed);
        m[72..76].copy_from_slice(&index_bytes);
        m[76..84].copy_from_slice(&now.to_le_bytes());
        m[84..92].copy_from_slice(&reading.price_micro.to_le_bytes());
        m[92..96].copy_from_slice(&reading.change_bps.to_le_bytes());
        m[96] = reading.mood;
        m[97] = reading.coin.len() as u8;
        m[98..98 + reading.coin.len()].copy_from_slice(reading.coin);
    }
    {
        let mut w = world.try_borrow_mut_data()?;
        w[72..76].copy_from_slice(&(index + 1).to_le_bytes());
    }
    msg!(
        "unchart moment {} seed {} coin {} price_micro {} change_bps {} mood {}",
        index,
        hex(&seed[..8]),
        core::str::from_utf8(reading.coin).unwrap_or("?"),
        reading.price_micro,
        reading.change_bps,
        reading.mood
    );
    Ok(())
}

fn hex(bytes: &[u8]) -> String {
    bytes.iter().map(|b| format!("{:02x}", b)).collect()
}
