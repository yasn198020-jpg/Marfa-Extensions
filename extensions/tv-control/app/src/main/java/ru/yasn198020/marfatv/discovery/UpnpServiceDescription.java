package ru.yasn198020.marfatv.discovery;
import java.util.*;
public final class UpnpServiceDescription {
 public final Set<String> actions;
 public UpnpServiceDescription(Set<String> a){actions=Collections.unmodifiableSet(new LinkedHashSet<>(a));}
 public boolean supports(String a){return actions.contains(a);}
 public boolean supportsVolumeReadWrite(){return supports("GetVolume")&&supports("SetVolume");}
}