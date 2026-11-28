package Plant {
    part def Compressor;
    part def Filter;
    part def Valve;
    part def Circuit {
        part pump : Compressor;
        part backupPump : Compressor;
        part strainer : Filter;
    }
}
