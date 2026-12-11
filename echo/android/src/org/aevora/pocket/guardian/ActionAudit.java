package org.aevora.pocket.guardian;

import java.io.IOException;

/** Metadata at the Guardian boundary. Action arguments and result content never enter the log. */
interface ActionAudit {
    enum Status { BLOCKED, REVIEW, APPROVED, COMPLETED, FAILED, CANCELLED, STOPPED }

    enum Reason {
        DEFAULT_POLICY("Default Guardian rule"),
        MATCHED_RULE("Matched a Guardian rule"),
        SAFETY_REVIEW("Guardian applied a safety rule"),
        FORBIDDEN_ZONE("Restricted app, screen or action"),
        ANDROID_ACCESS("Required Android access is unavailable"),
        REVIEW_REQUIRED("Waiting for your confirmation"),
        CLOUD_APPROVED("Approved for the hosted provider"),
        CLOUD_BLOCKED("Guardian blocked the hosted request"),
        CLOUD_DISABLED("Cloud requests were turned off"),
        CLOUD_CONNECTION_CHANGED("The connection changed during review"),
        CLOUD_BUDGET_UNAVAILABLE("The spending approval could not be reserved"),
        COMPLETED("Action accepted"),
        FAILED("Action did not complete"),
        NO_TARGET("The target app or feature is unavailable"),
        INVALID_REQUEST("The action details did not pass validation"),
        GRANT_REFUSED("The Guardian approval was invalid"),
        EXPIRED("The approval expired"),
        CANCELLED("The review was closed"),
        STOPPED("The request was stopped or replaced");

        final String label;
        Reason(String label) { this.label = label; }
    }

    final class Details {
        final Reason reason;
        final String rule;
        final int bytes;

        private Details(Reason reason, String rule, int bytes) {
            this.reason = reason;
            this.rule = rule != null && rule.matches("[A-Za-z0-9_.:-]{1,140}") ? rule : null;
            this.bytes = bytes;
        }

        static Details decision(Decision decision) {
            Reason reason;
            if (decision.forbiddenZone) reason = Reason.FORBIDDEN_ZONE;
            else if (!decision.floorsApplied.isEmpty()) reason = Reason.SAFETY_REVIEW;
            else if (decision.ruleId != null) reason = Reason.MATCHED_RULE;
            else if ("stopped".equals(decision.reason)) reason = Reason.STOPPED;
            else if ("layer not granted".equals(decision.reason)) reason = Reason.ANDROID_ACCESS;
            else reason = Reason.DEFAULT_POLICY;
            return new Details(reason, decision.ruleId, -1);
        }

        static Details reason(Reason reason) { return new Details(reason, null, -1); }
        static Details cloudBytes(int bytes) { return new Details(Reason.CLOUD_APPROVED, null, bytes); }

        static Reason failure(String code) {
            if (code == null) return Reason.FAILED;
            switch (code) {
                case "STOPPED": return Reason.STOPPED;
                case "EXPIRED": return Reason.EXPIRED;
                case "APP_NOT_INSTALLED": return Reason.NO_TARGET;
                case "INVALID_INPUT": return Reason.INVALID_REQUEST;
                case "GRANT_INVALID": return Reason.GRANT_REFUSED;
                case "PERMISSION_MISSING": return Reason.ANDROID_ACCESS;
                default: return Reason.FAILED;
            }
        }
    }

    void append(String request, ActionCategory category, Status status, String destination, Details details) throws IOException;
}
