# Extracto de documentación — M02 core-crypto
Fuente: §3 (arquitectura criptográfica, primitivas, routing tag, fingerprint). Tratar como hipótesis a verificar contra el código.

## §3 · Arquitectura criptográfica

```
X25519 (acuerdo de clave por contacto)
↓
HKDF (deriva chain_key_0, dos chains independientes: send/receive)
↓
Ratchet simétrico (chain key → message key, por mensaje)
↓
AEAD (AES-GCM)
```

- Las claves privadas nunca se comparten ni se exportan.
- El ratchet provee forward secrecy hacia atrás. No cubre mensajes futuros (no hay DH ratchet completo) — limitación aceptada para el MVP.
- `ratchetMode` por contacto determina el comportamiento. Hoy solo existe `RATCHET_MODE_SYMMETRIC` (implementado, incluyendo cifrado y descifrado reales). "Sin ratchet" y "ratchet completo" son future features con campo ya reservado.

### Primitivas implementadas (`core-crypto`)

- **`SymmetricRatchet`**: avanza la chain key un paso por mensaje vía HMAC-SHA256, derivando una message key distinta por paso (`advance()`), sin reconstrucción hacia atrás (backward secrecy). `currentChainKey()` permite leer el estado sin avanzar, usado para derivar el routing tag antes de consumir el paso.
- **`RoutingTag`**: `HMAC(chainKey, "routing")[:8 bytes]`. Deriva del estado actual de la chain (antes de `advance()`), reutilizando material ya producido por el ratchet.
- **`AeadCipher`**: AES-GCM sobre la message key derivada por paso. Nonce aleatorio de 96 bits por mensaje (no basado en contador), evitando reuso ante desincronización. Falla (excepción) ante autenticación inválida, sin resultado parcial.

### Routing tag (identificación de contacto)

- **Con ratchet**: `tag = HMAC(chain_key_receive, "routing")[:8]`. Avanza por mensaje.
- **Sin ratchet (futuro)**: `tag = HMAC(publicKey, "routing")[:8]` — estático.

### Fingerprint de contacto

Distinto de `RoutingTag`. `Fingerprint.of(publicKey)` deriva SHA-256 de la public key del contacto, truncado a 16 bytes, hex — identificador estático usado para lookup/display (`ContactEntity.fingerprint`), no para enrutamiento.

## §9 · Módulos relacionados (referencia)
- `core-crypto/`: X25519, SymmetricRatchet, HKDF, AeadCipher, RoutingTag, Fingerprint