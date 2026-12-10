package com.total.ai;

/** Safe diagnostic categories; messages never include prompts or generated text. */
public final class OfficialOutputProblem extends IllegalArgumentException {
    public enum Code { OUTPUT_TOKEN_LIMIT, INCOMPLETE_RESPONSE, EMPTY_RESPONSE, INVALID_JSON,
        RECIPE_MISSING_STEPS, RECIPE_MISSING_INGREDIENTS, RECIPE_MISSING_NAME, DIETARY_CONSTRAINT, SERVINGS_MISMATCH }
    private final Code code;
    public OfficialOutputProblem(Code code) {
        super(code.name());
        this.code = code;
    }
    public Code code() { return code; }
}
