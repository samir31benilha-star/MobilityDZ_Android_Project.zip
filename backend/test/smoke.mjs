import { randomUUID } from "node:crypto";
import { Pool } from "pg";
import { importPKCS8, SignJWT } from "jose";

const base = process.env.SMOKE_API_URL ?? "http://127.0.0.1:8080";
const db = new Pool({ connectionString: process.env.DATABASE_URL });
const privatePem = Buffer.from(process.env.JWT_PRIVATE_KEY_BASE64 ?? "", "base64").toString("utf8");
if (!privatePem) throw new Error("JWT_PRIVATE_KEY_BASE64 missing");
const privateKey = await importPKCS8(privatePem, "RS256");
const issuer = process.env.JWT_ISSUER;
const audience = process.env.JWT_AUDIENCE;
async function token(userId, role) {
  return new SignJWT({ role }).setProtectedHeader({ alg: "RS256", typ: "JWT" })
    .setIssuer(issuer).setAudience(audience).setSubject(userId).setIssuedAt().setExpirationTime("10m").sign(privateKey);
}
async function call(path, method = "GET", auth = null, body = undefined, expected = 200) {
  const response = await fetch(base + path, {
    method,
    headers: {
      ...(auth ? { Authorization: "Bearer " + auth } : {}),
      ...(body !== undefined ? { "Content-Type": "application/json" } : {})
    },
    body: body === undefined ? undefined : JSON.stringify(body)
  });
  const raw = await response.text();
  let data = {};
  try { data = JSON.parse(raw); } catch {}
  if (response.status !== expected) throw new Error(`${method} ${path}: expected HTTP ${expected}, got ${response.status}: ${raw}`);
  return data;
}
const customerId = randomUUID();
const adminId = randomUUID();
const phoneSuffix = String(Date.now()).slice(-8);
const customerPhone = "+21355" + phoneSuffix;
const adminPhone = "+21356" + phoneSuffix;
try {
  await db.query("INSERT INTO user_profiles (id, phone_e164, role) VALUES ($1,$2,'customer'),($3,$4,'admin')", [customerId, customerPhone, adminId, adminPhone]);
  const customerToken = await token(customerId, "customer");
  const adminToken = await token(adminId, "admin");
  await call("/v1/me", "GET", customerToken, undefined, 200);
  await call("/v1/auth/otp/start", "POST", null, { phone: customerPhone }, 503);

  const rideResult = await call("/v1/rides", "POST", customerToken, {
    pickup: "Oran centre", destination: "Aéroport d'Oran", rideClass: "economy"
  }, 201);
  const rideId = rideResult.ride.id;

  const application = await call("/v1/driver/applications", "POST", customerToken, {
    fullName: "Integration Test Driver", vehicleMake: "Renault", vehicleModel: "Symbol",
    vehicleYear: 2020, vehicleColor: "White", plateNumber: "TEST-0001"
  }, 201);
  await call(`/v1/admin/driver-applications/${application.application.id}/review`, "POST", adminToken, { decision: "approve" }, 200);
  const driverToken = await token(customerId, "driver");
  const available = await call("/v1/driver/rides/available", "GET", driverToken, undefined, 200);
  if (!available.rides.some((r) => r.id === rideId)) throw new Error("new ride missing from driver dispatch list");
  await call(`/v1/driver/rides/${rideId}/accept`, "POST", driverToken, {}, 200);
  await call("/v1/driver/location", "POST", driverToken, {
    latitude: 35.6971, longitude: -0.6308, accuracyMeters: 8, bearingDegrees: 90, speedMetersPerSecond: 3
  }, 200);
  const location = await call(`/v1/rides/${rideId}/location`, "GET", customerToken, undefined, 200);
  if (!location.location || Math.abs(location.location.latitude - 35.6971) > 0.0001) throw new Error("driver GPS location was not returned to ride customer");
  await call(`/v1/driver/rides/${rideId}/status`, "POST", driverToken, { status: "driver_arrived" }, 200);
  await call(`/v1/driver/rides/${rideId}/status`, "POST", driverToken, { status: "in_progress" }, 200);
  await call(`/v1/driver/rides/${rideId}/status`, "POST", driverToken, { status: "completed" }, 200);

  const service = await call("/v1/services/requests", "POST", customerToken, {
    serviceType: "parcel", pickup: "Oran", destination: "Bir El Djir", details: "Integration test parcel request"
  }, 201);
  const adminQueue = await call("/v1/admin/services/requests", "GET", adminToken, undefined, 200);
  if (!adminQueue.requests.some((r) => r.id === service.request.id)) throw new Error("service request missing from admin queue");
  await call(`/v1/admin/services/requests/${service.request.id}/status`, "POST", adminToken, { status: "accepted" }, 200);
  await call(`/v1/admin/services/requests/${service.request.id}/status`, "POST", adminToken, { status: "completed" }, 200);
  const history = await call("/v1/rides/me", "GET", customerToken, undefined, 200);
  if (!history.rides.some((r) => r.id === rideId && r.status === "completed")) throw new Error("completed ride missing from customer history");

  const cancellable = await call("/v1/rides", "POST", customerToken, {
    pickup: "Es Senia", destination: "Akid Lotfi", rideClass: "comfort"
  }, 201);
  await call(`/v1/rides/${cancellable.ride.id}/cancel`, "POST", customerToken, {}, 200);
  await call("/v1/me", "GET", null, undefined, 401);
  process.stdout.write("PASS: auth guard, OTP configuration guard, ride creation, driver application approval, dispatch, ride lifecycle, GPS access control, service queue, history and cancellation.\n");
} finally {
  await db.end();
}
