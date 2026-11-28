package Plant {
    part def Pump;
    part def Filter;
    part def Valve;
    part def Circuit {
        part pump : Pump;
        part backupPump : Pump;
        part strainer : Filter;
    }
}
