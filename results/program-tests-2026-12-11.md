# Pruebas del programa en devnet (11 dic 2026)

Programa: [`26TfAEXkZYPgS4EsnbLyYVFLgmjGKr31WgqoN8TNWNwZ`](https://explorer.solana.com/address/26TfAEXkZYPgS4EsnbLyYVFLgmjGKr31WgqoN8TNWNwZ?cluster=devnet) ·
script: `scripts/test-program.ts`

| Prueba | Resultado |
|---|---|
| Primer congelado: crea el mundo con semilla = SHA-256(firma) | ok · [tx](https://explorer.solana.com/tx/3jDGmoUEw65zVfCoUX1yuZEXc2LKPCwB64gUpJYv5X7SgJ9oy1gTQVhAhiDwvnB5gob9o2Q418LMcGd2jDZsNacD?cluster=devnet) |
| Segundo congelado: momento #1 (SKR, Clear), el mundo cuenta 2 | ok · [tx](https://explorer.solana.com/tx/5dcvJMnvNfMaC8Bz49bUzBC8aEyywqcVeMkW59hZPdq57CqovDKohdG3nrJEsVH6KKXHifGhZcLCJDUTZZYD8BQs?cluster=devnet) |
| Congelar sin prueba de firma | rechazado, error 2 (NoProof) |
| Prueba firmada por otra llave | rechazado, error 3 (BadProof) |
| Prueba sobre otro mensaje | rechazado, error 3 (BadProof) |
| Saltar al momento #5 | rechazado, error 4 (WrongAccount) |
| Clima inválido | rechazado, error 5 (BadData) |
| Congelado patrocinado: dueño con 0 SOL, paga Unchart | ok · [tx](https://explorer.solana.com/tx/4S968i4jM4yTGTDMoka4QeYnNsRNwR3vfTcVhenTKjxHYxqtNGdwE3zmrN551mj2otyUpjJqysL768b4TTJZXkKR?cluster=devnet) |
