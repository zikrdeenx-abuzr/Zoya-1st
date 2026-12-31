package com.neuropilot.core;

/** Only fixed choices cross the gateway boundary. No incoming correspondence or recipient fields. */
public final class ReplyBrief {
    private ReplyBrief() {}
    public static String prompt(SecretaryPolicy.Channel channel, SecretaryPolicy.Reply goal) {
        String request = switch (goal) {
            case ACKNOWLEDGE -> "thank the sender and acknowledge receipt";
            case REVIEW_LATER -> "say I will review this later";
            case CLARIFY -> "politely ask for more details";
        };
        return "Write one short " + channel.name() + " reply to " + request
                + ". Return only the reply. Use no names, links, or invented details.";
    }
    public static boolean acceptable(String suggestion) {
        return ConversationPolicy.validReply(suggestion) && MessagePolicy.validReply(suggestion)
                && SecretaryPolicy.risk(suggestion) == SecretaryPolicy.Risk.NORMAL
                && !suggestion.contains("@");
    }
}
