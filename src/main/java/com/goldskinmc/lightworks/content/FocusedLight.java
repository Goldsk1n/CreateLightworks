package com.goldskinmc.lightworks.content;

/**
 * A light that takes a Focusing Lens: a Searchlight, Floodlight or Headlight, or a Rotating Beacon (one lens for both its
 * beams; owner, Dec 12). The lens and focus live in its {@link LightState}.
 */
public interface FocusedLight {
    LightState lightState();

    /** Fits or takes off a lens and sets its focus: 0 (widest) to 15 (narrowest). Server; clients follow its data. */
    void setLens(boolean fitted, int focus);

    /** How wide the beam's core is at focus {@code step}, in whole degrees, as the Focus box shows it. */
    long focusWidth(int step);

    /** How far the beam's centre keeps full light (15) at its focus now, in whole blocks. */
    int fullLightReach();
}
