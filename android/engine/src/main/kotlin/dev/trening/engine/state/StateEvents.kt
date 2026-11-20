package dev.trening.engine.state

// Dogadjaji i efekti masina stanja (T023, D149). Kodovi su stabilni (idu u `state_transition.event`);
// samo se dodaju. Dogadjaji su po masini, isto ime moze da se ponovi u drugoj masini.

/** Dogadjaji po masini. */
object Events {
    object Macrocycle {
        val ACTIVATE = Event("activate")
        val BEGIN_REVIEW = Event("begin_review")
        val COMPLETE = Event("complete")
        val ARCHIVE = Event("archive")

        /** `review -> active`: nova revizija makrociklusa produzava horizont (`macrocycle_extend`). */
        val RESUME = Event("resume")
    }

    object Cycle {
        val START_TESTING = Event("start_testing")
        val START_CALIBRATING = Event("start_calibrating")
        val DISCARD = Event("discard")
        val BEGIN_TRAINING = Event("begin_training")
        val START_DELOAD = Event("start_deload")
        val END_DELOAD = Event("end_deload")
        val START_TAPER = Event("start_taper")
        val START_RETEST = Event("start_retest")
        val COMPLETE = Event("complete")
        val ENTER_BRIDGE = Event("enter_bridge")
        val PAUSE = Event("pause")
        val REQUIRE_ASSESSMENT = Event("require_assessment")
        val RESUME_TESTING = Event("resume_testing")
        val RESUME_CALIBRATING = Event("resume_calibrating")
        val RESUME_TRAINING = Event("resume_training")
        val RESUME_DELOAD = Event("resume_deload")
        val RESUME_TAPER = Event("resume_taper")
        val RESUME_RETESTING = Event("resume_retesting")
        val ABORT = Event("abort")
    }

    object Session {
        val MARK_READY = Event("mark_ready")
        val ADJUST = Event("adjust")
        val RESET = Event("reset")
        val START = Event("start")
        val COMPLETE = Event("complete")
        val FINISH_PARTIAL = Event("finish_partial")
        val SKIP = Event("skip")
    }

    /**
     * Predlozi: `plan_version`, `training_max_revision`, `phase_decision`, `macrocycle_revision`,
     * `accessory_progress` i `recovery_phase`.
     */
    object Proposal {
        val CONFIRM = Event("confirm")
        val REJECT = Event("reject")
        val EXPIRE = Event("expire")

        /** Zamenjen novijim predlogom ili promenom stanja (`obsolete`). */
        val SUPERSEDE = Event("supersede")
    }

    /** Samo `recovery_phase` (DB 2.2 `recovery_status`), pored `Proposal`. */
    object Recovery {
        val START = Event("start")
        val COMPLETE = Event("complete")
        val CANCEL = Event("cancel")
        val MERGE = Event("merge")
    }

    object Injury {
        val PAUSE = Event("pause")
        val RESUME = Event("resume")
        val REQUIRE_ASSESSMENT = Event("require_assessment")

        /** `assessment_required -> active`: procena je gotova, rezim ostaje. */
        val CONFIRM_ACTIVE = Event("confirm_active")
        val RESOLVE = Event("resolve")
    }

    object TestBattery {
        val START = Event("start")
        val EDIT_OBSERVATION = Event("edit_observation")
        val LOCK = Event("lock")
        val CANCEL = Event("cancel")
    }
}

/** Efekti koje app izvrsava u istoj transakciji kao prelaz (TECH 5.3). */
object Effects {
    val SET_ACTIVE_MARKER = Effect("set_active_marker")
    val CLEAR_ACTIVE_MARKER = Effect("clear_active_marker")
    val CLEAR_PLAN_MARKER = Effect("clear_plan_marker")
    val CLEAR_OPEN_MARKER = Effect("clear_open_marker")

    /** Pri ulasku u bridge/pauzu/procenu: sacuvaj indeks sablona (`recovery_phase.paused_template_week`). */
    val KEEP_TEMPLATE_INDEX = Effect("keep_template_index")
    val RESTORE_TEMPLATE_INDEX = Effect("restore_template_index")

    val APPLY_REVISION = Effect("apply_revision")
    val APPLY_TRAINING_MAX = Effect("apply_training_max")
    val APPLY_PHASE_DECISION = Effect("apply_phase_decision")
    val APPLY_MACROCYCLE_REVISION = Effect("apply_macrocycle_revision")
    val APPLY_ACCESSORY_PROGRESS = Effect("apply_accessory_progress")
    val LINK_MERGED_INTO = Effect("link_merged_into")
    val RECORD_SKIP_REASON = Effect("record_skip_reason")
    val LOCK_OBSERVATIONS = Effect("lock_observations")
    val STAMP_RESOLVED = Effect("stamp_resolved")
}
