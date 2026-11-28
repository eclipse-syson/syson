package Mission {
    part def Drone;
    part def Operator;
    part def Customer;
    use case def Deliver {
        subject drone : Drone;
        actor operator : Operator;
        actor customer : Customer;
    }
    use case delivery : Deliver;
}
