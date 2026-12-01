import "dotenv/config";
import { Pool } from "pg";

const phone = process.env.ADMIN_PHONE_E164?.trim();
const databaseUrl = process.env.DATABASE_URL;
if (!databaseUrl) throw new Error("DATABASE_URL is required");
if (!phone || !/^\+213[567][0-9]{8}$/.test(phone)) {
  throw new Error("Set ADMIN_PHONE_E164 to a verified Algerian number in E.164 format, e.g. +213550123456");
}
const db = new Pool({
  connectionString: databaseUrl,
  ssl: process.env.DATABASE_SSL === "true" ? { rejectUnauthorized: true } : undefined
});
try {
  const result = await db.query(
    "UPDATE user_profiles SET role = 'admin', updated_at = NOW() WHERE phone_e164 = $1 RETURNING id, phone_e164, role",
    [phone]
  );
  if (!result.rowCount) {
    throw new Error("No verified account found. Sign in through OTP first, then run this command.");
  }
  process.stdout.write(JSON.stringify(result.rows[0]) + "\n");
} finally {
  await db.end();
}
