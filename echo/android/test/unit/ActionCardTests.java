package org.aevora.pocket;

import java.util.Arrays;

/** PC tests for inline action card wording built from handoff request fields. */
public final class ActionCardTests {
    private static int passed;

    public static void main(String[] args) {
        directionsNameDestinationOriginAndMode();
        mapSearchNamesPlace();
        calendarPutsTimeInTitle();
        alarmNamesTimeAndLabel();
        phoneAndSmsShowExactMessage();
        emailNamesRecipientAndSubject();
        failuresSayWhatToDoNext();
        System.out.println(passed + " action card checks passed");
    }

    private static void directionsNameDestinationOriginAndMode() {
        ActionCardText.Summary card = ActionCardText.map("SW1A 1AA", "Westminster Abbey, London", "Walking", true, "Maps");
        equal("Directions to SW1A 1AA", card.title, "exact postcode in title");
        equal("[From · Westminster Abbey, London, Travel mode · Walking, Opens in Maps]", card.lines.toString(), "route lines");
        equal("Open directions", card.verb(), "directions verb");
        ActionCardText.Summary open = ActionCardText.map("SW1A 1AA", "", null, true, "Maps");
        equal("[From · Your location or choose in Maps, Travel mode · Choose in Maps, Opens in Maps]", open.lines.toString(),
            "missing origin and mode are left to Maps");
    }

    private static void mapSearchNamesPlace() {
        ActionCardText.Summary card = ActionCardText.map(" Largo do Carmo, Lisboa ", "", null, false, "Maps");
        equal("Map search for Largo do Carmo, Lisboa", card.title, "search title");
        equal("[Opens in Maps]", card.lines.toString(), "search has only the app line");
        equal("Open map search", card.verb(), "search verb");
        ActionCardText.Summary pinned = card.withTargetPackage("example.maps");
        equal(Arrays.asList("Opens in Maps", "Android app · example.maps"), pinned.lines, "review shows the bound package");
        equal(Arrays.asList("Opens in Maps"), card.lines, "binding does not alter the source summary");
    }

    private static void calendarPutsTimeInTitle() {
        String summary = "Team review\n\nStarts · Wed 20 Jan 2027, 15:30\nEnds · Wed 20 Jan 2027, 16:15\nEurope/London";
        ActionCardText.Summary card = ActionCardText.calendar("Team review", summary, "Calendar");
        equal("Team review · Wed 20 Jan 2027, 15:30", card.title, "title and start time");
        equal("[Ends · Wed 20 Jan 2027, 16:15, Europe/London, Opens in Calendar to edit and save]", card.lines.toString(),
            "end time, zone and app");
        equal("Add to calendar", card.verb(), "calendar verb");
    }

    private static void alarmNamesTimeAndLabel() {
        ActionCardText.Summary card = ActionCardText.alarm("07:30 · Weekdays\nLabel · Wake up", "Clock");
        equal("Alarm at 07:30 · Weekdays", card.title, "alarm time and repeat");
        equal("[Label · Wake up, Opens in Clock]", card.lines.toString(), "label and app");
        equal("Set alarm", card.verb(), "alarm verb");
    }

    private static void phoneAndSmsShowExactMessage() {
        ActionCardText.Summary dial = ActionCardText.phone("+12025550123", null, false, "Phone");
        equal("Call +12025550123", dial.title, "dial recipient");
        equal("Open dialler", dial.verb(), "dial verb");
        String longText = "Running late because the train stopped outside the station and we have been waiting here for ages now"
            + "\nMeet by the west entrance.";
        ActionCardText.Summary sms = ActionCardText.phone("+12025550123", longText, true, "Messages");
        equal("Message to +12025550123", sms.title, "sms recipient");
        equal("Message · " + longText, sms.lines.get(0), "review shows the whole message with its line breaks");
        equal("Open message", sms.verb(), "sms verb");
    }

    private static void emailNamesRecipientAndSubject() {
        ActionCardText.Summary card = ActionCardText.email("project@example.com", "Progress & notes", "Line 1\nLine 2", "Gmail");
        equal("Email to project@example.com", card.title, "email recipient");
        equal(Arrays.asList("Subject · Progress & notes", "Message · Line 1\nLine 2", "Opens in Gmail for you to send"),
            card.lines, "exact subject, exact message and app");
        equal("Open email draft. Email to project@example.com", card.spoken(), "concise TalkBack announcement");
        String subject = new String(new char[160]).replace('\0', 'x');
        equal("Subject · " + subject, ActionCardText.email("project@example.com", subject, "Body", "Gmail").lines.get(0),
            "subject is visible through the permitted limit");
    }

    private static void failuresSayWhatToDoNext() {
        equal("No maps app can open this — install Google Maps or choose another app.",
            ActionCardText.nextStep(ActionCardText.Kind.DIRECTIONS, "APP_NOT_INSTALLED", "The selected map app is unavailable."),
            "missing maps app");
        equal("This approval ended — make the request again.",
            ActionCardText.nextStep(ActionCardText.Kind.ALARM, "GRANT_INVALID", "This approval ended. Make the request again."),
            "expired approval");
        equal("Phone-only lock is on — turn it off, then ask again.",
            ActionCardText.nextStep(ActionCardText.Kind.SMS, "PHONE_ONLY", "Phone-only lock blocks phone handoffs."), "lock");
        equal("Guardian blocked this action. Ask again, or open the app yourself.",
            ActionCardText.nextStep(ActionCardText.Kind.EMAIL, "BLOCKED", "Guardian blocked this action."), "other failure");
        equal(Arrays.asList(ActionCardText.Kind.values()).size(), 7, "seven handoff kinds");
    }

    private static void equal(Object expected, Object actual, String name) {
        if (!expected.equals(actual)) throw new AssertionError(name + ": expected <" + expected + "> but was <" + actual + ">");
        passed++;
    }
}
