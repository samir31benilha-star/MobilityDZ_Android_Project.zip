import { generateKeyPairSync } from "node:crypto";

const pair = generateKeyPairSync("rsa", {
  modulusLength: 2048,
  publicKeyEncoding: { type: "spki", format: "pem" },
  privateKeyEncoding: { type: "pkcs8", format: "pem" }
});
process.stdout.write("JWT_PUBLIC_KEY_BASE64=" + Buffer.from(pair.publicKey).toString("base64") + "\n");
process.stdout.write("JWT_PRIVATE_KEY_BASE64=" + Buffer.from(pair.privateKey).toString("base64") + "\n");
process.stderr.write("IMPORTANT: keep JWT_PRIVATE_KEY_BASE64 secret. Do not commit it or put it in the Android APK.\n");
