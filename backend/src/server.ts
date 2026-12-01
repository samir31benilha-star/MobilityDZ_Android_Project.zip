import "dotenv/config";
import Fastify from "fastify";
import helmet from "@fastify/helmet";
import rateLimit from "@fastify/rate-limit";
import twilio from "twilio";
import { randomUUID } from "node:crypto";
import { readFile } from "node:fs/promises";
import { SignJWT, jwtVerify, importSPKI, importPKCS8 } from "jose";
import { Pool } from "pg";
import { z } from "zod";

const env = z.object({
  NODE_ENV: z.enum(["development", "test", "production"]).default("development"),
  HOST: z.string().default("0.0.0.0"),
  PORT: z.coerce.number().int().min(1).max(65535).default(8080),
  DATABASE_URL: z.string().min(1),
  DATABASE_SSL: z.enum(["true", "false"]).default("false"),
  JWT_ISSUER: z.string().url(),
  JWT_AUDIENCE: z.string().min(1),
  JWT_PUBLIC_KEY_BASE64: z.string().min(1),
  JWT_PRIVATE_KEY_BASE64: z.string().optional(),
  ACCESS_TOKEN_TTL_SECONDS: z.coerce.number().int().min(300).max(86400).default(3600),
  TWILIO_ACCOUNT_SID: z.string().optional(),
  TWILIO_AUTH_TOKEN: z.string().optional(),
  TWILIO_VERIFY_SERVICE_SID: z.string().optional()
}).parse(process.env);

const publicKeyPem = Buffer.from(env.JWT_PUBLIC_KEY_BASE64, "base64").toString("utf8");
const publicKey = await importSPKI(publicKeyPem, "RS256");
const privateKeyPem = env.JWT_PRIVATE_KEY_BASE64 ? Buffer.from(env.JWT_PRIVATE_KEY_BASE64, "base64").toString("utf8") : null;
const privateKey = privateKeyPem ? await importPKCS8(privateKeyPem, "RS256") : null;
const twilioReady = Boolean(env.TWILIO_ACCOUNT_SID && env.TWILIO_AUTH_TOKEN && env.TWILIO_VERIFY_SERVICE_SID);
const twilioClient = twilioReady ? twilio(env.TWILIO_ACCOUNT_SID!, env.TWILIO_AUTH_TOKEN!) : null;
const db = new Pool({ connectionString: env.DATABASE_URL, ssl: env.DATABASE_SSL === "true" ? { rejectUnauthorized: true } : undefined, max: 10, idleTimeoutMillis: 30_000, connectionTimeoutMillis: 5_000 });
const app = Fastify({ logger: true, bodyLimit: 32 * 1024, trustProxy: false });
await app.register(helmet);
await app.register(rateLimit, { max: 100, timeWindow: "1 minute" });

type AuthUser = { id: string; role: "customer" | "driver" | "admin" };
declare module "fastify" { interface FastifyRequest { authUser: AuthUser | null } }
app.decorateRequest("authUser", null);
const publicOtpPaths = new Set(["/v1/auth/otp/start", "/v1/auth/otp/verify"]);
app.addHook("preHandler", async (request, reply) => {
  if (!request.url.startsWith("/v1/") || publicOtpPaths.has(request.url.split("?")[0] ?? "")) return;
  const header = request.headers.authorization;
  if (!header?.startsWith("Bearer ")) return reply.code(401).send({ error: "unauthorized" });
  try {
    const token = header.slice(7);
    const verified = await jwtVerify(token, publicKey, { issuer: env.JWT_ISSUER, audience: env.JWT_AUDIENCE, algorithms: ["RS256"] });
    const sub = verified.payload.sub;
    const role = verified.payload.role;
    if (!sub || (role !== "customer" && role !== "driver" && role !== "admin")) throw new Error("invalid claims");
    request.authUser = { id: sub, role };
  } catch { return reply.code(401).send({ error: "invalid_token" }); }
});

function normalizeAlgerianPhone(input: string): string | null {
  const compact = input.replace(/[\\s().-]/g, "");
  let digits = compact;
  if (digits.startsWith("+213")) digits = digits.slice(4);
  else if (digits.startsWith("00213")) digits = digits.slice(5);
  else if (digits.startsWith("0")) digits = digits.slice(1);
  if (!/^[567][0-9]{8}$/.test(digits)) return null;
  return `+213${digits}`;
}
const phoneSchema = z.object({ phone: z.string().trim().min(8).max(24) });
app.post("/v1/auth/otp/start", { config: { rateLimit: { max: 3, timeWindow: "10 minutes" } } }, async (request, reply) => {
  const parsed = phoneSchema.safeParse(request.body);
  if (!parsed.success) return reply.code(400).send({ error: "invalid_phone" });
  const phone = normalizeAlgerianPhone(parsed.data.phone);
  if (!phone) return reply.code(400).send({ error: "unsupported_algerian_mobile_number" });
  if (!twilioClient || !env.TWILIO_VERIFY_SERVICE_SID) return reply.code(503).send({ error: "sms_provider_not_configured" });
  try {
    const result = await twilioClient.verify.v2.services(env.TWILIO_VERIFY_SERVICE_SID).verifications.create({ to: phone, channel: "sms" });
    return reply.code(202).send({ status: result.status, channel: "sms", phoneMasked: `${phone.slice(0,5)}******${phone.slice(-2)}` });
  } catch (error) { request.log.warn({ err: error }, "OTP delivery failed"); return reply.code(502).send({ error: "otp_delivery_failed" }); }
});
const verifySchema = z.object({ phone: z.string().trim().min(8).max(24), code: z.string().regex(/^[0-9]{4,10}$/) });
app.post("/v1/auth/otp/verify", { config: { rateLimit: { max: 5, timeWindow: "10 minutes" } } }, async (request, reply) => {
  const parsed = verifySchema.safeParse(request.body);
  if (!parsed.success) return reply.code(400).send({ error: "invalid_request" });
  const phone = normalizeAlgerianPhone(parsed.data.phone);
  if (!phone) return reply.code(400).send({ error: "unsupported_algerian_mobile_number" });
  if (!twilioClient || !env.TWILIO_VERIFY_SERVICE_SID) return reply.code(503).send({ error: "sms_provider_not_configured" });
  if (!privateKey) return reply.code(503).send({ error: "jwt_signing_key_not_configured" });
  try {
    const check = await twilioClient.verify.v2.services(env.TWILIO_VERIFY_SERVICE_SID).verificationChecks.create({ to: phone, code: parsed.data.code });
    if (check.status !== "approved") return reply.code(401).send({ error: "invalid_or_expired_code" });
    const profile = await db.query("INSERT INTO user_profiles (id, phone_e164, role) VALUES ($1, $2, $3) ON CONFLICT (phone_e164) DO UPDATE SET updated_at = NOW() RETURNING id, display_name, phone_e164, role", [randomUUID(), phone, "customer"]);
    const user = profile.rows[0] as { id: string; role: "customer" | "driver" | "admin" };
    const accessToken = await new SignJWT({ role: user.role }).setProtectedHeader({ alg: "RS256", typ: "JWT" }).setIssuer(env.JWT_ISSUER).setAudience(env.JWT_AUDIENCE).setSubject(user.id).setIssuedAt().setExpirationTime(`${env.ACCESS_TOKEN_TTL_SECONDS}s`).sign(privateKey);
    return { accessToken, tokenType: "Bearer", expiresIn: env.ACCESS_TOKEN_TTL_SECONDS, profile: profile.rows[0] };
  } catch (error) { request.log.warn({ err: error }, "OTP verification or account creation failed"); return reply.code(502).send({ error: "otp_verification_failed" }); }
});

app.get("/health", async (_request, reply) => {
  try { await db.query("SELECT 1"); return { status: "ok", database: "connected", smsProviderConfigured: twilioReady }; }
  catch { return reply.code(503).send({ status: "degraded", database: "unavailable", smsProviderConfigured: twilioReady }); }
});

app.get("/v1/me", async (request, reply) => {
  const result = await db.query("SELECT id, display_name, phone_e164, role, created_at FROM user_profiles WHERE id = $1", [request.authUser!.id]);
  if (!result.rowCount) return reply.code(404).send({ error: "profile_not_found" });
  return { profile: result.rows[0] };
});

const createRideSchema = z.object({
  pickup: z.string().trim().min(2).max(180),
  destination: z.string().trim().min(2).max(180),
  rideClass: z.enum(["economy", "comfort", "family"])
});

app.post("/v1/rides", async (request, reply) => {
  if (request.authUser!.role !== "customer") return reply.code(403).send({ error: "customer_role_required" });
  const parsed = createRideSchema.safeParse(request.body);
  if (!parsed.success) return reply.code(400).send({ error: "invalid_request", details: parsed.error.flatten() });
  const { pickup, destination, rideClass } = parsed.data;
  const result = await db.query(
    "INSERT INTO rides (customer_id, pickup_label, destination_label, ride_class, status) VALUES ($1, $2, $3, $4, $5) RETURNING id, pickup_label, destination_label, ride_class, status, created_at",
    [request.authUser!.id, pickup, destination, rideClass, "requested"]
  );
  return reply.code(201).send({ ride: result.rows[0] });
});

app.get("/v1/rides/me", async (request) => {
  const result = await db.query(
    "SELECT id, pickup_label, destination_label, ride_class, status, created_at FROM rides WHERE customer_id = $1 ORDER BY created_at DESC LIMIT 50",
    [request.authUser!.id]
  );
  return { rides: result.rows };
});

app.setErrorHandler((error, request, reply) => {
  request.log.error({ err: error }, "request failed");
  return reply.code(500).send({ error: "internal_server_error" });
});
app.addHook("onClose", async () => { await db.end(); });
try {
  const schema = await readFile(new URL("../db/schema.sql", import.meta.url), "utf8");
  await db.query(schema);
  app.log.info("Database schema checked and applied");
  await app.listen({ host: env.HOST, port: env.PORT });
}
catch (error) { app.log.error(error); await db.end(); process.exit(1); }
