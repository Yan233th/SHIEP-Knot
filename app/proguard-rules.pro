# hev JNI registers every native method declared on TunnelService at load time.
# R8 must not strip unused natives (e.g. TProxyGetStats) or System.loadLibrary crashes.
-keepclasseswithmembernames,includedescriptorclasses class * {
    native <methods>;
}

-keep class io.github.yan233th.shiepknot.vpn.TunnelService {
    native <methods>;
}
