package com.sentinelbank.ai.model;

/** The form the model has to fill in. json: a JSON schema where every field is required. */
public record JsonSchema(String name, String json) {
}
