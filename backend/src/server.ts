import "dotenv/config";
import Fastify from "fastify";
import helmet from "@fastify/helmet";
import rateLimit from "@fastify/rate-limit";
import { jwtVerify, importSPKI } from "jose";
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
  JWT_PUBLIC_KEY_BASE64: z.string().min(1)
}).parse(process.env);

const publicKeyPem = Buffer.from(env.JWT_PUBLIC_KEY_BASE64, "base64").toString("utf8");
const publicKey = await importSPKI(publicKeyPem, "RS256");
const db = new Pool({ connectionString: env.DATABASE_URL, ssl: env.DATABASE_SSL === "true" ? { rejectUnauthorized: true } : undefined, max: 10, idleTimeoutMillis: 30_000, connectionTimeoutMillis: 5_000 });
const app = Fastify({ logger: true, bodyLimit: 32 * 1024, trustProxy: false });
await app.register(helmet);
await app.register(rateLimit, { max: 100, timeWindow: "1 minute" });

type AuthUser = { id: string; role: "customer" | "driver" | "admin" };
declare module "fastify" { interface FastifyRequest { authUser: AuthUser | null } }
app.decorateRequest("authUser", null);
app.addHook("preHandler", async (request, reply) => {
  if (!request.url.startsWith("/v1/")) return;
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

app.get("/health", async (_request, reply) => {
  try { await db.query("SELECT 1"); return { status: "ok", database: "connected" }; }
  catch { return reply.code(503).send({ status: "degraded", database: "unavailable" }); }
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
try { await app.listen({ host: env.HOST, port: env.PORT }); }
catch (error) { app.log.error(error); await db.end(); process.exit(1); }
