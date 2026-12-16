package free.rm.skytube.engine.api;

/**
 * Supported YouTube extraction engine backends.
 */
public enum EngineType {
    NEWPIPE("NewPipeExtractor"),
    SMARTTUBE("SmartTube");

    private final String displayName;

    EngineType(String displayName) {
        this.displayName = displayName;
    }

    public String getDisplayName() {
        return displayName;
    }
}
