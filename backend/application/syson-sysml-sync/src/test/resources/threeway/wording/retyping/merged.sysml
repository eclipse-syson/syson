package Kitchen {
    private import Appliances::*;

    package Appliances {
        part def Appliance;
        part def Oven :> Appliance;
        part def Cooker :> Appliance;
        part def Sink :> Appliance;
    }

    part kitchen {
        part oven : Appliances::Cooker;
        part sink : Sink;
        part tap : Sink;
    }
}
