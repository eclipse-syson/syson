package Mission {
    part def Quadcopter;
    part def Operator;
    part def Customer;
    use case def Deliver {
        subject drone : Quadcopter;
        actor operator : Operator;
        actor customer : Customer;
    }
    use case delivery : Deliver;
}
