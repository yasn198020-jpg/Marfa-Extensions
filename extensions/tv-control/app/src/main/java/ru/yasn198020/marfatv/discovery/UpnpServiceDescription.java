package ru.yasn198020.marfatv.discovery;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;

public final class UpnpServiceDescription {
    public final Set<String> actions;
    public UpnpServiceDescription(Set<String> actions) { this.actions=Collections.unmodifiableSet(new LinkedHashSet<>(actions)); }
    public boolean supports(String action) { return actions.contains(action); }
    public boolean supportsVolumeReadWrite() { return supports("GetVolume") && supports("SetVolume"); }
}