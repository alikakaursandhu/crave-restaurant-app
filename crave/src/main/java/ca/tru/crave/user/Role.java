package ca.tru.crave.user;

/** Roles from the "System roles" table. Guests are simply unauthenticated visitors. */
public enum Role {
    CUSTOMER,
    SERVICE,
    KITCHEN,
    RIDER,
    MANAGER;

    public boolean isStaff() {
        return this != CUSTOMER;
    }

    public String authority() {
        return "ROLE_" + name();
    }
}
