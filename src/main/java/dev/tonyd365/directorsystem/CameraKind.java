package dev.tonyd365.directorsystem;

/** The kinds of camera. All are paired and tallied the same way; the track value of a rig means a different thing for each. */
public enum CameraKind {
    /** A studio camera on a tripod: pan, tilt and zoom. */
    TRIPOD(true),
    /** A camera on a slider rail: it also moves along the rail (track). */
    SLIDER(false),
    /** A camera on a crane: the boom swings with pan and lifts and lowers with track. */
    JIB(true);

    /** Whether this model has a microphone built in (a shotgun mic on top; the slider has none). */
    public final boolean builtInMic;

    CameraKind(boolean builtInMic) {
        this.builtInMic = builtInMic;
    }
}
