package com.vaadin.demo.nordicsupply.feedback;

/**
 * Thrown when the feedback was not posted to Slack. It has no message and no cause, because the message of an I/O
 * error can contain the webhook URL, which is a secret.
 */
public class FeedbackNotSentException extends RuntimeException {}
