CREATE TYPE "public"."arm" AS ENUM('levi', 'desni');--> statement-breakpoint
CREATE TYPE "public"."audit_event" AS ENUM('login_uspeh', 'login_neuspeh', 'login_zakljucan', '2fa_neuspeh', '2fa_ukljucen', 'backup_kodovi_novi', 'lozinka_promenjena', 'sesija_opozvana', 'odjava_sve', 'ciklus_kreiran', 'maxevi_zakljucani', 'faza_potvrdjena', 'izvoz');--> statement-breakpoint
CREATE TYPE "public"."block_kind" AS ENUM('ravne', 'top_backoff', 'superset', 'kompleks', 'silazne', 'piramida_silazna', 'piramida_puna', 'lestvica', 'emom', 'talas', 'tempo', 'myo', 'jr', 'ladder', 'kruzni', 'active_rest', 'abs', 'hiit', 'tekst', 'test');--> statement-breakpoint
CREATE TYPE "public"."cycle_status" AS ENUM('testiranje', 'trening', 'deload', 'retest', 'zavrsen', 'prekinut');--> statement-breakpoint
CREATE TYPE "public"."day_status" AS ENUM('planiran', 'delimicno', 'zavrsen', 'preskocen');--> statement-breakpoint
CREATE TYPE "public"."day_type" AS ENUM('upper', 'noge', 'odmor', 'test');--> statement-breakpoint
CREATE TYPE "public"."dips_phase" AS ENUM('P0', 'P1', 'P2', 'P3', 'P4');--> statement-breakpoint
CREATE TYPE "public"."elbow_phase" AS ENUM('L0', 'L1', 'L2', 'L3', 'L4');--> statement-breakpoint
CREATE TYPE "public"."elbow_side" AS ENUM('spolja', 'unutra');--> statement-breakpoint
CREATE TYPE "public"."goal" AS ENUM('max', 'izdrzljivost', 'izgled');--> statement-breakpoint
CREATE TYPE "public"."max_source" AS ENUM('testirano', 'izvedeno', 'rir_korigovano', 'prenet');--> statement-breakpoint
CREATE TYPE "public"."pain_moment" AS ENUM('tokom', 'sutradan');--> statement-breakpoint
CREATE TYPE "public"."phase_decision_kind" AS ENUM('napred', 'ponovi', 'nazad');--> statement-breakpoint
CREATE TYPE "public"."phase_kind" AS ENUM('L', 'P');--> statement-breakpoint
CREATE TYPE "public"."plan_version_reason" AS ENUM('inicijalno', 'promena_faze');--> statement-breakpoint
CREATE TYPE "public"."rest_kind" AS ENUM('fiksna', 'do', 'minimalna', 'emom', 'po_ponavljanju', 'active_rest', 'nema');--> statement-breakpoint
CREATE TYPE "public"."template_id" AS ENUM('zimski', 'beast', 'letnji');--> statement-breakpoint
CREATE TYPE "public"."test_code" AS ENUM('AZ', 'Z', 'Zs', 'N', 'Ns', 'A', 'P', 'Ps', 'S', 'B', 'BUR', 'BEEP_Z', 'BEEP_S', 'BEEP_P', 'P_GUMA');--> statement-breakpoint
CREATE TYPE "public"."test_kind" AS ENUM('pocetni', 'retest');--> statement-breakpoint
CREATE TYPE "public"."week_kind" AS ENUM('test', 'trening', 'lakat_deload', 'deload', 'retest');--> statement-breakpoint
CREATE TABLE "account" (
	"id" text PRIMARY KEY NOT NULL,
	"account_id" text NOT NULL,
	"provider_id" text NOT NULL,
	"user_id" text NOT NULL,
	"access_token" text,
	"refresh_token" text,
	"id_token" text,
	"access_token_expires_at" timestamp with time zone,
	"refresh_token_expires_at" timestamp with time zone,
	"scope" text,
	"password" text,
	"created_at" timestamp with time zone DEFAULT now() NOT NULL,
	"updated_at" timestamp with time zone NOT NULL
);
--> statement-breakpoint
CREATE TABLE "session" (
	"id" text PRIMARY KEY NOT NULL,
	"expires_at" timestamp with time zone NOT NULL,
	"token" text NOT NULL,
	"created_at" timestamp with time zone DEFAULT now() NOT NULL,
	"updated_at" timestamp with time zone NOT NULL,
	"ip_address" text,
	"user_agent" text,
	"user_id" text NOT NULL,
	CONSTRAINT "session_token_unique" UNIQUE("token")
);
--> statement-breakpoint
CREATE TABLE "two_factor" (
	"id" text PRIMARY KEY NOT NULL,
	"secret" text NOT NULL,
	"backup_codes" text NOT NULL,
	"user_id" text NOT NULL,
	"verified" boolean DEFAULT true,
	"failed_verification_count" integer DEFAULT 0,
	"locked_until" timestamp with time zone
);
--> statement-breakpoint
CREATE TABLE "user" (
	"id" text PRIMARY KEY NOT NULL,
	"name" text NOT NULL,
	"email" text NOT NULL,
	"email_verified" boolean DEFAULT false NOT NULL,
	"image" text,
	"created_at" timestamp with time zone DEFAULT now() NOT NULL,
	"updated_at" timestamp with time zone DEFAULT now() NOT NULL,
	"username" text,
	"display_username" text,
	"two_factor_enabled" boolean DEFAULT false,
	CONSTRAINT "user_email_unique" UNIQUE("email"),
	CONSTRAINT "user_username_unique" UNIQUE("username")
);
--> statement-breakpoint
CREATE TABLE "verification" (
	"id" text PRIMARY KEY NOT NULL,
	"identifier" text NOT NULL,
	"value" text NOT NULL,
	"expires_at" timestamp with time zone NOT NULL,
	"created_at" timestamp with time zone DEFAULT now() NOT NULL,
	"updated_at" timestamp with time zone DEFAULT now() NOT NULL
);
--> statement-breakpoint
CREATE TABLE "cycle" (
	"id" uuid PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
	"user_id" text NOT NULL,
	"goal" "goal" NOT NULL,
	"template" "template_id" NOT NULL,
	"elbow_mode" boolean NOT NULL,
	"status" "cycle_status" DEFAULT 'testiranje' NOT NULL,
	"start_date" date NOT NULL,
	"end_date" date,
	"training_weeks" smallint NOT NULL,
	"schedule_snapshot" jsonb NOT NULL,
	"inputs" jsonb DEFAULT '{}'::jsonb NOT NULL,
	"start_elbow_phase" "elbow_phase",
	"start_dips_phase" "dips_phase",
	"engine_version" text,
	"previous_cycle_id" uuid,
	"maxes_locked_at" timestamp with time zone,
	"created_at" timestamp with time zone DEFAULT now() NOT NULL,
	"completed_at" timestamp with time zone,
	CONSTRAINT "cycle_elbow_mode_phase" CHECK ("cycle"."elbow_mode" = ("cycle"."start_elbow_phase" IS NOT NULL)),
	CONSTRAINT "cycle_training_weeks_positive" CHECK ("cycle"."training_weeks" > 0),
	CONSTRAINT "cycle_end_after_start" CHECK ("cycle"."end_date" IS NULL OR "cycle"."end_date" >= "cycle"."start_date")
);
--> statement-breakpoint
CREATE TABLE "test_result" (
	"id" uuid PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
	"cycle_id" uuid NOT NULL,
	"kind" "test_kind" NOT NULL,
	"test_code" "test_code" NOT NULL,
	"raw_value" integer,
	"effective_value" integer NOT NULL,
	"source" "max_source" NOT NULL,
	"band" text,
	"plan_day_id" uuid,
	"tested_on" date,
	"updated_at" timestamp with time zone DEFAULT now() NOT NULL,
	CONSTRAINT "test_result_cycle_kind_code_uq" UNIQUE("cycle_id","kind","test_code"),
	CONSTRAINT "test_result_raw_range" CHECK ("test_result"."raw_value" IS NULL OR "test_result"."raw_value" BETWEEN 0 AND 500),
	CONSTRAINT "test_result_effective_nonneg" CHECK ("test_result"."effective_value" >= 0)
);
--> statement-breakpoint
CREATE TABLE "pain_log" (
	"id" uuid PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
	"user_id" text NOT NULL,
	"cycle_id" uuid NOT NULL,
	"plan_day_id" uuid NOT NULL,
	"moment" "pain_moment" NOT NULL,
	"arm" "arm" NOT NULL,
	"side" "elbow_side" NOT NULL,
	"score" smallint NOT NULL,
	"exercise_code" text,
	"note" text,
	"client_id" uuid NOT NULL,
	"client_updated_at" timestamp with time zone NOT NULL,
	"logged_at" timestamp with time zone NOT NULL,
	CONSTRAINT "pain_log_client_id_uq" UNIQUE("client_id"),
	CONSTRAINT "pain_log_day_moment_arm_side_uq" UNIQUE("plan_day_id","moment","arm","side"),
	CONSTRAINT "pain_log_score_range" CHECK ("pain_log"."score" BETWEEN 0 AND 10)
);
--> statement-breakpoint
CREATE TABLE "phase_decision" (
	"id" uuid PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
	"cycle_id" uuid NOT NULL,
	"phase_kind" "phase_kind" NOT NULL,
	"from_phase" text NOT NULL,
	"to_phase" text NOT NULL,
	"decision" "phase_decision_kind" NOT NULL,
	"evidence" jsonb NOT NULL,
	"proposed_at" timestamp with time zone DEFAULT now() NOT NULL,
	"confirmed_at" timestamp with time zone,
	"dismissed_at" timestamp with time zone,
	"effective_from" date,
	CONSTRAINT "phase_decision_phase_values" CHECK (("phase_decision"."phase_kind" = 'L'
          AND "phase_decision"."from_phase" IN ('L0', 'L1', 'L2', 'L3', 'L4')
          AND "phase_decision"."to_phase" IN ('L0', 'L1', 'L2', 'L3', 'L4'))
        OR ("phase_decision"."phase_kind" = 'P'
          AND "phase_decision"."from_phase" IN ('P0', 'P1', 'P2', 'P3', 'P4')
          AND "phase_decision"."to_phase" IN ('P0', 'P1', 'P2', 'P3', 'P4'))),
	CONSTRAINT "phase_decision_not_both" CHECK ("phase_decision"."confirmed_at" IS NULL OR "phase_decision"."dismissed_at" IS NULL)
);
--> statement-breakpoint
CREATE TABLE "audit_log" (
	"id" uuid PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
	"user_id" text,
	"event" "audit_event" NOT NULL,
	"username_key" text,
	"ip" "inet",
	"user_agent" text,
	"metadata" jsonb DEFAULT '{}'::jsonb NOT NULL,
	"created_at" timestamp with time zone DEFAULT now() NOT NULL,
	CONSTRAINT "audit_log_user_agent_len" CHECK ("audit_log"."user_agent" IS NULL OR char_length("audit_log"."user_agent") <= 512)
);
--> statement-breakpoint
CREATE TABLE "login_lockout" (
	"username_key" text PRIMARY KEY NOT NULL,
	"failed_count" integer DEFAULT 0 NOT NULL,
	"lockouts" integer DEFAULT 0 NOT NULL,
	"locked_until" timestamp with time zone,
	"last_failed_at" timestamp with time zone,
	"updated_at" timestamp with time zone DEFAULT now() NOT NULL
);
--> statement-breakpoint
CREATE TABLE "tolerated_volume" (
	"id" uuid PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
	"user_id" text NOT NULL,
	"exercise_code" text NOT NULL,
	"reps_per_set" integer,
	"total_per_session" integer,
	"note" text,
	"updated_at" timestamp with time zone DEFAULT now() NOT NULL,
	CONSTRAINT "tolerated_volume_user_exercise_uq" UNIQUE("user_id","exercise_code"),
	CONSTRAINT "tolerated_volume_reps_per_set_range" CHECK ("tolerated_volume"."reps_per_set" IS NULL OR "tolerated_volume"."reps_per_set" BETWEEN 1 AND 200),
	CONSTRAINT "tolerated_volume_total_range" CHECK ("tolerated_volume"."total_per_session" IS NULL OR "tolerated_volume"."total_per_session" BETWEEN 1 AND 2000),
	CONSTRAINT "tolerated_volume_any_value" CHECK ("tolerated_volume"."reps_per_set" IS NOT NULL OR "tolerated_volume"."total_per_session" IS NOT NULL)
);
--> statement-breakpoint
CREATE TABLE "user_settings" (
	"user_id" text PRIMARY KEY NOT NULL,
	"schedule" jsonb DEFAULT '{"pon":"upper","uto":"noge","sre":"odmor","cet":"upper","pet":"noge","sub":"upper","ned":"odmor"}'::jsonb NOT NULL,
	"rehab_enabled" boolean DEFAULT true NOT NULL,
	"rehab_text" text DEFAULT 'Rehab podlaktice' NOT NULL,
	"prehab_enabled" boolean DEFAULT true NOT NULL,
	"prehab_text" text DEFAULT 'Prehab ramena' NOT NULL,
	"sound_enabled" boolean DEFAULT true NOT NULL,
	"vibration_enabled" boolean DEFAULT true NOT NULL,
	"timezone" text DEFAULT 'Europe/Belgrade' NOT NULL,
	"updated_at" timestamp with time zone DEFAULT now() NOT NULL
);
--> statement-breakpoint
CREATE TABLE "plan_block" (
	"id" uuid PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
	"plan_day_id" uuid NOT NULL,
	"position" smallint NOT NULL,
	"kind" "block_kind" NOT NULL,
	"label" text,
	"sets" smallint,
	"rest_kind" "rest_kind" NOT NULL,
	"rest_sec" integer,
	"rest_per_rep_sec" smallint,
	"emom_interval_sec" smallint,
	"text" text,
	"meta" jsonb DEFAULT '{}'::jsonb NOT NULL,
	CONSTRAINT "plan_block_day_position_uq" UNIQUE("plan_day_id","position"),
	CONSTRAINT "plan_block_sets_positive" CHECK ("plan_block"."sets" IS NULL OR "plan_block"."sets" >= 1),
	CONSTRAINT "plan_block_rest_nonneg" CHECK (("plan_block"."rest_sec" IS NULL OR "plan_block"."rest_sec" >= 0)
        AND ("plan_block"."rest_per_rep_sec" IS NULL OR "plan_block"."rest_per_rep_sec" >= 0)
        AND ("plan_block"."emom_interval_sec" IS NULL OR "plan_block"."emom_interval_sec" > 0))
);
--> statement-breakpoint
CREATE TABLE "plan_day" (
	"id" uuid PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
	"cycle_id" uuid NOT NULL,
	"plan_version_id" uuid NOT NULL,
	"date" date NOT NULL,
	"week_index" smallint NOT NULL,
	"week_kind" "week_kind" NOT NULL,
	"template_week" smallint,
	"template_day" smallint,
	"day_type" "day_type" NOT NULL,
	"title" text NOT NULL,
	"elbow_phase" "elbow_phase",
	"dips_phase" "dips_phase",
	"status" "day_status" DEFAULT 'planiran' NOT NULL,
	"completed_at" timestamp with time zone,
	"superseded_at" timestamp with time zone,
	"notes" text,
	CONSTRAINT "plan_day_week_index_nonneg" CHECK ("plan_day"."week_index" >= 0)
);
--> statement-breakpoint
CREATE TABLE "plan_item" (
	"id" uuid PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
	"plan_block_id" uuid NOT NULL,
	"position" smallint NOT NULL,
	"exercise_code" text NOT NULL,
	"base_code" "test_code",
	"base_value" integer,
	"pct" numeric(4, 2),
	"planned_pct" numeric(4, 2),
	"reps" integer,
	"reps_scheme" integer[],
	"duration_sec" integer,
	"per_leg" boolean DEFAULT false NOT NULL,
	"band" text,
	"substituted_from" text,
	"note" text,
	CONSTRAINT "plan_item_block_position_uq" UNIQUE("plan_block_id","position"),
	CONSTRAINT "plan_item_one_target" CHECK (num_nonnulls("plan_item"."reps", "plan_item"."reps_scheme", "plan_item"."duration_sec") = 1),
	CONSTRAINT "plan_item_pct_range" CHECK (("plan_item"."pct" IS NULL OR "plan_item"."pct" >= 0) AND ("plan_item"."planned_pct" IS NULL OR "plan_item"."planned_pct" >= 0)),
	CONSTRAINT "plan_item_values_nonneg" CHECK (("plan_item"."reps" IS NULL OR "plan_item"."reps" >= 0)
        AND ("plan_item"."duration_sec" IS NULL OR "plan_item"."duration_sec" >= 0)
        AND ("plan_item"."base_value" IS NULL OR "plan_item"."base_value" >= 0))
);
--> statement-breakpoint
CREATE TABLE "plan_version" (
	"id" uuid PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
	"cycle_id" uuid NOT NULL,
	"version" integer NOT NULL,
	"reason" "plan_version_reason" NOT NULL,
	"from_date" date NOT NULL,
	"engine_version" text NOT NULL,
	"inputs_hash" text NOT NULL,
	"phase_decision_id" uuid,
	"created_at" timestamp with time zone DEFAULT now() NOT NULL,
	CONSTRAINT "plan_version_cycle_version_uq" UNIQUE("cycle_id","version"),
	CONSTRAINT "plan_version_positive" CHECK ("plan_version"."version" >= 1)
);
--> statement-breakpoint
CREATE TABLE "set_log" (
	"id" uuid PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
	"plan_item_id" uuid NOT NULL,
	"set_index" smallint NOT NULL,
	"target_reps" integer,
	"actual_reps" integer,
	"actual_duration_sec" integer,
	"done" boolean DEFAULT true NOT NULL,
	"client_id" uuid NOT NULL,
	"client_updated_at" timestamp with time zone NOT NULL,
	"created_at" timestamp with time zone DEFAULT now() NOT NULL,
	"updated_at" timestamp with time zone DEFAULT now() NOT NULL,
	CONSTRAINT "set_log_client_id_uq" UNIQUE("client_id"),
	CONSTRAINT "set_log_item_set_uq" UNIQUE("plan_item_id","set_index"),
	CONSTRAINT "set_log_set_index_nonneg" CHECK ("set_log"."set_index" >= 0),
	CONSTRAINT "set_log_actual_reps_range" CHECK ("set_log"."actual_reps" IS NULL OR "set_log"."actual_reps" BETWEEN 0 AND 999),
	CONSTRAINT "set_log_duration_nonneg" CHECK ("set_log"."actual_duration_sec" IS NULL OR "set_log"."actual_duration_sec" >= 0)
);
--> statement-breakpoint
ALTER TABLE "account" ADD CONSTRAINT "account_user_id_user_id_fk" FOREIGN KEY ("user_id") REFERENCES "public"."user"("id") ON DELETE cascade ON UPDATE no action;--> statement-breakpoint
ALTER TABLE "session" ADD CONSTRAINT "session_user_id_user_id_fk" FOREIGN KEY ("user_id") REFERENCES "public"."user"("id") ON DELETE cascade ON UPDATE no action;--> statement-breakpoint
ALTER TABLE "two_factor" ADD CONSTRAINT "two_factor_user_id_user_id_fk" FOREIGN KEY ("user_id") REFERENCES "public"."user"("id") ON DELETE cascade ON UPDATE no action;--> statement-breakpoint
ALTER TABLE "cycle" ADD CONSTRAINT "cycle_user_id_user_id_fk" FOREIGN KEY ("user_id") REFERENCES "public"."user"("id") ON DELETE cascade ON UPDATE no action;--> statement-breakpoint
ALTER TABLE "cycle" ADD CONSTRAINT "cycle_previous_cycle_id_cycle_id_fk" FOREIGN KEY ("previous_cycle_id") REFERENCES "public"."cycle"("id") ON DELETE set null ON UPDATE no action;--> statement-breakpoint
ALTER TABLE "test_result" ADD CONSTRAINT "test_result_cycle_id_cycle_id_fk" FOREIGN KEY ("cycle_id") REFERENCES "public"."cycle"("id") ON DELETE cascade ON UPDATE no action;--> statement-breakpoint
ALTER TABLE "test_result" ADD CONSTRAINT "test_result_plan_day_id_plan_day_id_fk" FOREIGN KEY ("plan_day_id") REFERENCES "public"."plan_day"("id") ON DELETE set null ON UPDATE no action;--> statement-breakpoint
ALTER TABLE "pain_log" ADD CONSTRAINT "pain_log_user_id_user_id_fk" FOREIGN KEY ("user_id") REFERENCES "public"."user"("id") ON DELETE cascade ON UPDATE no action;--> statement-breakpoint
ALTER TABLE "pain_log" ADD CONSTRAINT "pain_log_cycle_id_cycle_id_fk" FOREIGN KEY ("cycle_id") REFERENCES "public"."cycle"("id") ON DELETE cascade ON UPDATE no action;--> statement-breakpoint
ALTER TABLE "pain_log" ADD CONSTRAINT "pain_log_plan_day_id_plan_day_id_fk" FOREIGN KEY ("plan_day_id") REFERENCES "public"."plan_day"("id") ON DELETE cascade ON UPDATE no action;--> statement-breakpoint
ALTER TABLE "phase_decision" ADD CONSTRAINT "phase_decision_cycle_id_cycle_id_fk" FOREIGN KEY ("cycle_id") REFERENCES "public"."cycle"("id") ON DELETE cascade ON UPDATE no action;--> statement-breakpoint
ALTER TABLE "audit_log" ADD CONSTRAINT "audit_log_user_id_user_id_fk" FOREIGN KEY ("user_id") REFERENCES "public"."user"("id") ON DELETE set null ON UPDATE no action;--> statement-breakpoint
ALTER TABLE "tolerated_volume" ADD CONSTRAINT "tolerated_volume_user_id_user_id_fk" FOREIGN KEY ("user_id") REFERENCES "public"."user"("id") ON DELETE cascade ON UPDATE no action;--> statement-breakpoint
ALTER TABLE "user_settings" ADD CONSTRAINT "user_settings_user_id_user_id_fk" FOREIGN KEY ("user_id") REFERENCES "public"."user"("id") ON DELETE cascade ON UPDATE no action;--> statement-breakpoint
ALTER TABLE "plan_block" ADD CONSTRAINT "plan_block_plan_day_id_plan_day_id_fk" FOREIGN KEY ("plan_day_id") REFERENCES "public"."plan_day"("id") ON DELETE cascade ON UPDATE no action;--> statement-breakpoint
ALTER TABLE "plan_day" ADD CONSTRAINT "plan_day_cycle_id_cycle_id_fk" FOREIGN KEY ("cycle_id") REFERENCES "public"."cycle"("id") ON DELETE cascade ON UPDATE no action;--> statement-breakpoint
ALTER TABLE "plan_day" ADD CONSTRAINT "plan_day_plan_version_id_plan_version_id_fk" FOREIGN KEY ("plan_version_id") REFERENCES "public"."plan_version"("id") ON DELETE cascade ON UPDATE no action;--> statement-breakpoint
ALTER TABLE "plan_item" ADD CONSTRAINT "plan_item_plan_block_id_plan_block_id_fk" FOREIGN KEY ("plan_block_id") REFERENCES "public"."plan_block"("id") ON DELETE cascade ON UPDATE no action;--> statement-breakpoint
ALTER TABLE "plan_version" ADD CONSTRAINT "plan_version_cycle_id_cycle_id_fk" FOREIGN KEY ("cycle_id") REFERENCES "public"."cycle"("id") ON DELETE cascade ON UPDATE no action;--> statement-breakpoint
ALTER TABLE "plan_version" ADD CONSTRAINT "plan_version_phase_decision_id_phase_decision_id_fk" FOREIGN KEY ("phase_decision_id") REFERENCES "public"."phase_decision"("id") ON DELETE set null ON UPDATE no action;--> statement-breakpoint
ALTER TABLE "set_log" ADD CONSTRAINT "set_log_plan_item_id_plan_item_id_fk" FOREIGN KEY ("plan_item_id") REFERENCES "public"."plan_item"("id") ON DELETE cascade ON UPDATE no action;--> statement-breakpoint
CREATE INDEX "account_user_id_idx" ON "account" USING btree ("user_id");--> statement-breakpoint
CREATE INDEX "session_user_id_idx" ON "session" USING btree ("user_id");--> statement-breakpoint
CREATE INDEX "two_factor_secret_idx" ON "two_factor" USING btree ("secret");--> statement-breakpoint
CREATE INDEX "two_factor_user_id_idx" ON "two_factor" USING btree ("user_id");--> statement-breakpoint
CREATE INDEX "verification_identifier_idx" ON "verification" USING btree ("identifier");--> statement-breakpoint
CREATE UNIQUE INDEX "cycle_one_active" ON "cycle" USING btree ("user_id") WHERE "cycle"."status" NOT IN ('zavrsen', 'prekinut');--> statement-breakpoint
CREATE INDEX "cycle_user_created_idx" ON "cycle" USING btree ("user_id","created_at");--> statement-breakpoint
CREATE INDEX "pain_log_cycle_logged_idx" ON "pain_log" USING btree ("cycle_id","logged_at");--> statement-breakpoint
CREATE UNIQUE INDEX "phase_decision_one_open" ON "phase_decision" USING btree ("cycle_id","phase_kind") WHERE "phase_decision"."confirmed_at" IS NULL AND "phase_decision"."dismissed_at" IS NULL;--> statement-breakpoint
CREATE INDEX "audit_log_user_created_idx" ON "audit_log" USING btree ("user_id","created_at" desc);--> statement-breakpoint
CREATE INDEX "audit_log_event_created_idx" ON "audit_log" USING btree ("event","created_at" desc);--> statement-breakpoint
CREATE INDEX "audit_log_created_idx" ON "audit_log" USING btree ("created_at");--> statement-breakpoint
CREATE UNIQUE INDEX "plan_day_current" ON "plan_day" USING btree ("cycle_id","date") WHERE "plan_day"."superseded_at" IS NULL;--> statement-breakpoint
CREATE INDEX "plan_day_cycle_week_idx" ON "plan_day" USING btree ("cycle_id","week_index");--> statement-breakpoint
CREATE INDEX "plan_day_version_idx" ON "plan_day" USING btree ("plan_version_id");