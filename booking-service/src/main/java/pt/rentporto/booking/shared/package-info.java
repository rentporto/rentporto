/**
 * Configuration shared by the three modules: security and persistence. It holds no business rules, so it is an open
 * module that every other module may use.
 */
@ApplicationModule(displayName = "Shared", type = ApplicationModule.Type.OPEN)
package pt.rentporto.booking.shared;

import org.springframework.modulith.ApplicationModule;
