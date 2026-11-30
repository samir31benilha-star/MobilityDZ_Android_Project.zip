CREATE EXTENSION IF NOT EXISTS pgcrypto;

CREATE TABLE IF NOT EXISTS user_profiles (
  id UUID PRIMARY KEY,
  display_name VARCHAR(120),
  phone_e164 VARCHAR(20) UNIQUE,
  role VARCHAR(16) NOT NULL CHECK (role IN ('customer', 'driver', 'admin')),
  created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS rides (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  customer_id UUID NOT NULL REFERENCES user_profiles(id),
  driver_id UUID REFERENCES user_profiles(id),
  pickup_label VARCHAR(180) NOT NULL,
  destination_label VARCHAR(180) NOT NULL,
  ride_class VARCHAR(16) NOT NULL CHECK (ride_class IN ('economy', 'comfort', 'family')),
  status VARCHAR(24) NOT NULL CHECK (status IN ('requested', 'accepted', 'driver_arrived', 'in_progress', 'completed', 'cancelled')),
  created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS rides_customer_created_idx ON rides(customer_id, created_at DESC);
CREATE INDEX IF NOT EXISTS rides_driver_status_idx ON rides(driver_id, status);
CREATE INDEX IF NOT EXISTS rides_status_created_idx ON rides(status, created_at);
