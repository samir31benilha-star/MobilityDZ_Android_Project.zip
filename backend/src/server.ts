import "dotenv/config";
import Fastify from "fastify";
import helmet from "@fastify/helmet";
import rateLimit from "@fastify/rate-limit";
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


async function twilioVerifyRequest(path: "Verifications" | "VerificationCheck", fields: Record<string, string>): Promise<{ status?: string }> {
  if (!twilioReady) throw new Error("SMS provider is not configured");
  const serviceUrl = `https://verify.twilio.com/v2/Services/${encodeURIComponent(env.TWILIO_VERIFY_SERVICE_SID!)}/${path}`;
  const authorization = Buffer.from(`${env.TWILIO_ACCOUNT_SID!}:${env.TWILIO_AUTH_TOKEN!}`).toString("base64");
  const response = await fetch(serviceUrl, {
    method: "POST",
    headers: {
      Authorization: `Basic ${authorization}`,
      "Content-Type": "application/x-www-form-urlencoded"
    },
    body: new URLSearchParams(fields),
    signal: AbortSignal.timeout(12_000)
  });
  const raw = await response.text();
  let data: { status?: string; code?: number } = {};
  try { data = JSON.parse(raw) as { status?: string; code?: number }; } catch { /* ignore provider response body */ }
  if (!response.ok) throw new Error(`Twilio Verify request failed with HTTP ${response.status} (code ${data.code ?? "unknown"})`);
  return data;
}

const db = new Pool({ connectionString: env.DATABASE_URL, ssl: env.DATABASE_SSL === "true" ? { rejectUnauthorized: true } : undefined, max: 10, idleTimeoutMillis: 30_000, connectionTimeoutMillis: 5_000 });
const app = Fastify({ logger: true, bodyLimit: 32 * 1024, trustProxy: env.NODE_ENV === "production" });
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
  const compact = input.replace(/[\s().-]/g, "");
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
  if (!twilioReady) return reply.code(503).send({ error: "sms_provider_not_configured" });
  try {
    const result = await twilioVerifyRequest("Verifications", { To: phone, Channel: "sms" });
    return reply.code(202).send({ status: result.status, channel: "sms", phoneMasked: `${phone.slice(0,5)}******${phone.slice(-2)}` });
  } catch (error) { request.log.warn({ err: error }, "OTP delivery failed"); return reply.code(502).send({ error: "otp_delivery_failed" }); }
});
const verifySchema = z.object({ phone: z.string().trim().min(8).max(24), code: z.string().regex(/^[0-9]{4,10}$/) });
app.post("/v1/auth/otp/verify", { config: { rateLimit: { max: 5, timeWindow: "10 minutes" } } }, async (request, reply) => {
  const parsed = verifySchema.safeParse(request.body);
  if (!parsed.success) return reply.code(400).send({ error: "invalid_request" });
  const phone = normalizeAlgerianPhone(parsed.data.phone);
  if (!phone) return reply.code(400).send({ error: "unsupported_algerian_mobile_number" });
  if (!twilioReady) return reply.code(503).send({ error: "sms_provider_not_configured" });
  if (!privateKey) return reply.code(503).send({ error: "jwt_signing_key_not_configured" });
  try {
    const check = await twilioVerifyRequest("VerificationCheck", { To: phone, Code: parsed.data.code });
    if (check.status !== "approved") return reply.code(401).send({ error: "invalid_or_expired_code" });
    const profile = await db.query("INSERT INTO user_profiles (id, phone_e164, role) VALUES ($1, $2, $3) ON CONFLICT (phone_e164) DO UPDATE SET updated_at = NOW() RETURNING id, display_name, phone_e164, role", [randomUUID(), phone, "customer"]);
    const user = profile.rows[0] as { id: string; role: "customer" | "driver" | "admin" };
    const accessToken = await new SignJWT({ role: user.role }).setProtectedHeader({ alg: "RS256", typ: "JWT" }).setIssuer(env.JWT_ISSUER).setAudience(env.JWT_AUDIENCE).setSubject(user.id).setIssuedAt().setExpirationTime(`${env.ACCESS_TOKEN_TTL_SECONDS}s`).sign(privateKey);
    return { accessToken, tokenType: "Bearer", expiresIn: env.ACCESS_TOKEN_TTL_SECONDS, profile: profile.rows[0] };
  } catch (error) { request.log.warn({ err: error }, "OTP verification or account creation failed"); return reply.code(502).send({ error: "otp_verification_failed" }); }
});

app.get("/health", async (_request, reply) => {
  try { await db.query("SELECT 1"); return { status: "ok", database: "connected", smsProviderConfigured: twilioReady, authConfigured: Boolean(privateKey) }; }
  catch { return reply.code(503).send({ status: "degraded", database: "unavailable", smsProviderConfigured: twilioReady, authConfigured: Boolean(privateKey) }); }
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
    "SELECT id, pickup_label, destination_label, ride_class, status, created_at FROM rides WHERE customer_id = $1 OR driver_id = $1 ORDER BY created_at DESC LIMIT 50",
    [request.authUser!.id]
  );
  return { rides: result.rows };
});


const driverApplicationSchema = z.object({
  fullName: z.string().trim().min(3).max(120),
  vehicleMake: z.string().trim().min(2).max(60),
  vehicleModel: z.string().trim().min(1).max(60),
  vehicleYear: z.number().int().min(1990).max(new Date().getFullYear() + 1),
  vehicleColor: z.string().trim().min(2).max(40),
  plateNumber: z.string().trim().min(3).max(24)
});

app.post("/v1/driver/applications", async (request, reply) => {
  if (request.authUser!.role !== "customer") return reply.code(403).send({ error: "customer_role_required" });
  const parsed = driverApplicationSchema.safeParse(request.body);
  if (!parsed.success) return reply.code(400).send({ error: "invalid_application", details: parsed.error.flatten() });
  const a = parsed.data;
  const result = await db.query(
    `INSERT INTO driver_applications (user_id, full_name, vehicle_make, vehicle_model, vehicle_year, vehicle_color, plate_number)
     VALUES ($1,$2,$3,$4,$5,$6,$7)
     ON CONFLICT (user_id) DO UPDATE SET full_name=EXCLUDED.full_name, vehicle_make=EXCLUDED.vehicle_make,
       vehicle_model=EXCLUDED.vehicle_model, vehicle_year=EXCLUDED.vehicle_year, vehicle_color=EXCLUDED.vehicle_color,
       plate_number=EXCLUDED.plate_number, status='pending', updated_at=NOW()
     WHERE driver_applications.status <> 'approved'
     RETURNING id, status, created_at, updated_at`,
    [request.authUser!.id, a.fullName, a.vehicleMake, a.vehicleModel, a.vehicleYear, a.vehicleColor, a.plateNumber]
  );
  if (!result.rowCount) return reply.code(409).send({ error: "driver_application_already_approved" });
  return reply.code(201).send({ application: result.rows[0] });
});

app.get("/v1/driver/applications/me", async (request, reply) => {
  const result = await db.query("SELECT id, full_name, vehicle_make, vehicle_model, vehicle_year, vehicle_color, plate_number, status, created_at, updated_at FROM driver_applications WHERE user_id=$1", [request.authUser!.id]);
  return { application: result.rows[0] ?? null };
});

app.get("/v1/admin/driver-applications", async (request, reply) => {
  if (request.authUser!.role !== "admin") return reply.code(403).send({ error: "admin_role_required" });
  const result = await db.query("SELECT id, user_id, full_name, vehicle_make, vehicle_model, vehicle_year, vehicle_color, plate_number, status, created_at FROM driver_applications WHERE status='pending' ORDER BY created_at ASC LIMIT 100");
  return { applications: result.rows };
});

app.post("/v1/admin/driver-applications/:id/review", async (request, reply) => {
  if (request.authUser!.role !== "admin") return reply.code(403).send({ error: "admin_role_required" });
  const params = z.object({ id: z.string().uuid() }).safeParse(request.params);
  const body = z.object({ decision: z.enum(["approve", "reject"]) }).safeParse(request.body);
  if (!params.success || !body.success) return reply.code(400).send({ error: "invalid_request" });
  const client = await db.connect();
  try {
    await client.query("BEGIN");
    const appRow = await client.query("SELECT user_id, status FROM driver_applications WHERE id=$1 FOR UPDATE", [params.data.id]);
    if (!appRow.rowCount || appRow.rows[0].status !== "pending") {
      await client.query("ROLLBACK");
      return reply.code(409).send({ error: "application_not_pending" });
    }
    const nextStatus = body.data.decision === "approve" ? "approved" : "rejected";
    await client.query("UPDATE driver_applications SET status=$2, reviewer_id=$3, reviewed_at=NOW(), updated_at=NOW() WHERE id=$1", [params.data.id, nextStatus, request.authUser!.id]);
    if (nextStatus === "approved") await client.query("UPDATE user_profiles SET role='driver', updated_at=NOW() WHERE id=$1", [appRow.rows[0].user_id]);
    await client.query("COMMIT");
    return { status: nextStatus };
  } catch (error) {
    await client.query("ROLLBACK");
    throw error;
  } finally { client.release(); }
});

app.get("/v1/driver/rides/available", async (request, reply) => {
  if (request.authUser!.role !== "driver") return reply.code(403).send({ error: "driver_role_required" });
  const approved = await db.query("SELECT 1 FROM driver_applications WHERE user_id=$1 AND status='approved'", [request.authUser!.id]);
  if (!approved.rowCount) return reply.code(403).send({ error: "driver_not_approved" });
  const result = await db.query("SELECT id, pickup_label, destination_label, ride_class, status, created_at FROM rides WHERE status='requested' AND driver_id IS NULL ORDER BY created_at ASC LIMIT 50");
  return { rides: result.rows };
});

app.post("/v1/driver/rides/:id/accept", async (request, reply) => {
  if (request.authUser!.role !== "driver") return reply.code(403).send({ error: "driver_role_required" });
  const params = z.object({ id: z.string().uuid() }).safeParse(request.params);
  if (!params.success) return reply.code(400).send({ error: "invalid_ride_id" });
  const approved = await db.query("SELECT 1 FROM driver_applications WHERE user_id=$1 AND status='approved'", [request.authUser!.id]);
  if (!approved.rowCount) return reply.code(403).send({ error: "driver_not_approved" });
  const client = await db.connect();
  try {
    await client.query("BEGIN");
    const ride = await client.query("SELECT id, status, driver_id FROM rides WHERE id=$1 FOR UPDATE", [params.data.id]);
    if (!ride.rowCount || ride.rows[0].status !== "requested" || ride.rows[0].driver_id) {
      await client.query("ROLLBACK");
      return reply.code(409).send({ error: "ride_no_longer_available" });
    }
    const updated = await client.query("UPDATE rides SET driver_id=$2, status='accepted', updated_at=NOW() WHERE id=$1 RETURNING id, pickup_label, destination_label, ride_class, status, created_at", [params.data.id, request.authUser!.id]);
    await client.query("COMMIT");
    return { ride: updated.rows[0] };
  } catch (error) {
    await client.query("ROLLBACK");
    throw error;
  } finally { client.release(); }
});

app.post("/v1/driver/rides/:id/status", async (request, reply) => {
  if (request.authUser!.role !== "driver") return reply.code(403).send({ error: "driver_role_required" });
  const params = z.object({ id: z.string().uuid() }).safeParse(request.params);
  const body = z.object({ status: z.enum(["driver_arrived", "in_progress", "completed"]) }).safeParse(request.body);
  if (!params.success || !body.success) return reply.code(400).send({ error: "invalid_request" });
  const expected: Record<string, string> = { driver_arrived: "accepted", in_progress: "driver_arrived", completed: "in_progress" };
  const result = await db.query(
    "UPDATE rides SET status=$3, updated_at=NOW() WHERE id=$1 AND driver_id=$2 AND status=$4 RETURNING id, status, updated_at",
    [params.data.id, request.authUser!.id, body.data.status, expected[body.data.status]]
  );
  if (!result.rowCount) return reply.code(409).send({ error: "invalid_ride_transition_or_not_assigned" });
  return { ride: result.rows[0] };
});

app.post("/v1/rides/:id/cancel", async (request, reply) => {
  if (request.authUser!.role !== "customer") return reply.code(403).send({ error: "customer_role_required" });
  const params = z.object({ id: z.string().uuid() }).safeParse(request.params);
  if (!params.success) return reply.code(400).send({ error: "invalid_ride_id" });
  const result = await db.query(
    "UPDATE rides SET status='cancelled', updated_at=NOW() WHERE id=$1 AND customer_id=$2 AND status='requested' RETURNING id, status, updated_at",
    [params.data.id, request.authUser!.id]
  );
  if (!result.rowCount) return reply.code(409).send({ error: "ride_cannot_be_cancelled" });
  return { ride: result.rows[0] };
});


const driverLocationSchema = z.object({
  latitude: z.number().min(-90).max(90),
  longitude: z.number().min(-180).max(180),
  accuracyMeters: z.number().min(0).max(1000).optional(),
  bearingDegrees: z.number().min(0).max(360).optional(),
  speedMetersPerSecond: z.number().min(0).max(100).optional()
});

app.post("/v1/driver/location", async (request, reply) => {
  if (request.authUser!.role !== "driver") return reply.code(403).send({ error: "driver_role_required" });
  const parsed = driverLocationSchema.safeParse(request.body);
  if (!parsed.success) return reply.code(400).send({ error: "invalid_location", details: parsed.error.flatten() });
  const approved = await db.query("SELECT 1 FROM driver_applications WHERE user_id=$1 AND status='approved'", [request.authUser!.id]);
  if (!approved.rowCount) return reply.code(403).send({ error: "driver_not_approved" });
  const p = parsed.data;
  const result = await db.query(
    `INSERT INTO driver_locations (driver_id, latitude, longitude, accuracy_meters, bearing_degrees, speed_meters_per_second, updated_at)
     VALUES ($1,$2,$3,$4,$5,$6,NOW())
     ON CONFLICT (driver_id) DO UPDATE SET latitude=EXCLUDED.latitude, longitude=EXCLUDED.longitude,
       accuracy_meters=EXCLUDED.accuracy_meters, bearing_degrees=EXCLUDED.bearing_degrees,
       speed_meters_per_second=EXCLUDED.speed_meters_per_second, updated_at=NOW()
     RETURNING latitude, longitude, accuracy_meters, bearing_degrees, speed_meters_per_second, updated_at`,
    [request.authUser!.id, p.latitude, p.longitude, p.accuracyMeters ?? null, p.bearingDegrees ?? null, p.speedMetersPerSecond ?? null]
  );
  return { location: result.rows[0] };
});

app.get("/v1/rides/:id/location", async (request, reply) => {
  const params = z.object({ id: z.string().uuid() }).safeParse(request.params);
  if (!params.success) return reply.code(400).send({ error: "invalid_ride_id" });
  const ride = await db.query("SELECT customer_id, driver_id, status FROM rides WHERE id=$1", [params.data.id]);
  if (!ride.rowCount) return reply.code(404).send({ error: "ride_not_found" });
  const row = ride.rows[0] as { customer_id: string; driver_id: string | null; status: string };
  if (request.authUser!.id !== row.customer_id && request.authUser!.id !== row.driver_id) return reply.code(403).send({ error: "ride_access_denied" });
  if (!row.driver_id) return { location: null, status: row.status };
  const location = await db.query(
    "SELECT latitude, longitude, accuracy_meters, bearing_degrees, speed_meters_per_second, updated_at FROM driver_locations WHERE driver_id=$1",
    [row.driver_id]
  );
  return { location: location.rows[0] ?? null, status: row.status };
});


const serviceRequestSchema = z.object({
  serviceType: z.enum(["intercity", "parcel", "marketplace", "support"]),
  pickup: z.string().trim().max(180).optional().default(""),
  destination: z.string().trim().max(180).optional().default(""),
  details: z.string().trim().min(5).max(2000)
}).superRefine((value, ctx) => {
  if (value.serviceType === "intercity" && (!value.pickup || !value.destination)) {
    ctx.addIssue({ code: z.ZodIssueCode.custom, message: "pickup_and_destination_required" });
  }
});

app.post("/v1/services/requests", async (request, reply) => {
  if (request.authUser!.role !== "customer") return reply.code(403).send({ error: "customer_role_required" });
  const parsed = serviceRequestSchema.safeParse(request.body);
  if (!parsed.success) return reply.code(400).send({ error: "invalid_service_request", details: parsed.error.flatten() });
  const p = parsed.data;
  const result = await db.query(
    "INSERT INTO service_requests (customer_id, service_type, pickup_label, destination_label, details, status) VALUES ($1,$2,$3,$4,$5,'submitted') RETURNING id, service_type, pickup_label, destination_label, details, status, created_at",
    [request.authUser!.id, p.serviceType, p.pickup || null, p.destination || null, p.details]
  );
  return reply.code(201).send({ request: result.rows[0] });
});

app.get("/v1/services/requests/me", async (request) => {
  const result = await db.query(
    "SELECT id, service_type, pickup_label, destination_label, details, status, created_at FROM service_requests WHERE customer_id=$1 ORDER BY created_at DESC LIMIT 50",
    [request.authUser!.id]
  );
  return { requests: result.rows };
});

app.get("/v1/admin/services/requests", async (request, reply) => {
  if (request.authUser!.role !== "admin") return reply.code(403).send({ error: "admin_role_required" });
  const result = await db.query(
    "SELECT id, customer_id, service_type, pickup_label, destination_label, details, status, created_at FROM service_requests WHERE status IN ('submitted','accepted','in_progress') ORDER BY created_at ASC LIMIT 100"
  );
  return { requests: result.rows };
});

app.post("/v1/admin/services/requests/:id/status", async (request, reply) => {
  if (request.authUser!.role !== "admin") return reply.code(403).send({ error: "admin_role_required" });
  const params = z.object({ id: z.string().uuid() }).safeParse(request.params);
  const body = z.object({ status: z.enum(["accepted", "in_progress", "completed", "rejected"]) }).safeParse(request.body);
  if (!params.success || !body.success) return reply.code(400).send({ error: "invalid_request" });
  const result = await db.query(
    "UPDATE service_requests SET status=$2, updated_at=NOW() WHERE id=$1 AND status IN ('submitted','accepted','in_progress') RETURNING id, status",
    [params.data.id, body.data.status]
  );
  if (!result.rowCount) return reply.code(409).send({ error: "service_request_not_active" });
  return { request: result.rows[0] };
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
