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

CREATE TABLE IF NOT EXISTS driver_applications (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  user_id UUID NOT NULL UNIQUE REFERENCES user_profiles(id),
  full_name VARCHAR(120) NOT NULL,
  vehicle_make VARCHAR(60) NOT NULL,
  vehicle_model VARCHAR(60) NOT NULL,
  vehicle_year INTEGER NOT NULL CHECK (vehicle_year BETWEEN 1990 AND 2100),
  vehicle_color VARCHAR(40) NOT NULL,
  plate_number VARCHAR(24) NOT NULL,
  status VARCHAR(16) NOT NULL DEFAULT 'pending' CHECK (status IN ('pending', 'approved', 'rejected')),
  reviewer_id UUID REFERENCES user_profiles(id),
  reviewed_at TIMESTAMPTZ,
  created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS driver_applications_status_created_idx ON driver_applications(status, created_at);

CREATE TABLE IF NOT EXISTS driver_locations (
  driver_id UUID PRIMARY KEY REFERENCES user_profiles(id) ON DELETE CASCADE,
  latitude DOUBLE PRECISION NOT NULL CHECK (latitude BETWEEN -90 AND 90),
  longitude DOUBLE PRECISION NOT NULL CHECK (longitude BETWEEN -180 AND 180),
  accuracy_meters DOUBLE PRECISION,
  bearing_degrees DOUBLE PRECISION,
  speed_meters_per_second DOUBLE PRECISION,
  updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS service_requests (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  customer_id UUID NOT NULL REFERENCES user_profiles(id),
  service_type VARCHAR(20) NOT NULL CHECK (service_type IN ('intercity','parcel','marketplace','support')),
  pickup_label VARCHAR(180),
  destination_label VARCHAR(180),
  details TEXT NOT NULL CHECK (char_length(details) BETWEEN 5 AND 2000),
  status VARCHAR(20) NOT NULL DEFAULT 'submitted' CHECK (status IN ('submitted','accepted','in_progress','completed','rejected')),
  created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS service_requests_customer_created_idx ON service_requests(customer_id, created_at DESC);
CREATE INDEX IF NOT EXISTS service_requests_status_created_idx ON service_requests(status, created_at);
