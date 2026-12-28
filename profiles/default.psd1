# Default debloat profile: the state of the reference stick, without personal data.
# install.ps1 writes profiles/local.psd1 (git-ignored) from your answers and uses that instead.
# Levels in packages.csv: safe < balanced < max < exp. "keep" is never touched.
@{
    Name           = 'default'

    # Levels to apply
    Levels         = @('safe', 'balanced', 'max')

    # Areas to leave alone even if their level is included ("area" column in packages.csv)
    #   alexa       = voice search + Alexa        push     = device messaging (Alexa needs it)
    #   cast        = casting from a phone (DIAL) + the Fire TV phone app
    #   profiles    = profile picker              livetv   = channel guide
    #   prime-video = Prime Video                 ota      = system updates (blocked unless listed here)
    KeepAreas      = @('alexa', 'push', 'cast', 'profiles')

    # Single packages to keep anyway
    KeepPackages   = @()

    # "exp" packages approved after trying them one at a time
    ExtraPackages  = @()

    # disable   = pm disable-user --user 0   (undo: pm enable)
    # uninstall = pm uninstall -k --user 0   (undo: cmd package install-existing)
    Method         = 'disable'

    # Private DNS (DNS over TLS) host name, e.g. 'abc123.dns.nextdns.io'. Empty = leave as is.
    PrivateDns     = ''

    # Levels of settings.csv to apply
    SettingsLevels = @('safe', 'balanced')
}
