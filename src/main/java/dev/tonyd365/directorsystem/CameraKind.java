package dev.tonyd365.directorsystem;

/** The kinds of camera. All are paired and tallied the same way; the track value of a rig means a different thing for each. */
public enum CameraKind {
    /** A studio camera on a tripod: pan, tilt and zoom. */
    TRIPOD,
    /** A camera on a slider rail: it also moves along the rail (track). */
    SLIDER,
    /** A camera on a crane: the boom swings with pan and lifts and lowers with track. */
    JIB
}
