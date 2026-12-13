package com.candidatelite.tenant;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.UUID;

import javax.sql.DataSource;

import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

import com.candidatelite.exception.UnknownTenantException;

class TenantConnectionProviderTest {

    private final TenantSchemaRegistry registry = mock(TenantSchemaRegistry.class);
    private final DataSource pool = mock(DataSource.class);
    private final Connection connection = mock(Connection.class);
    private final TenantConnectionProvider provider = new TenantConnectionProvider(registry);

    @Test
    void pointsTheConnectionAtTheTenantSchemaAndCommitsTheSwitch() throws SQLException {
        UUID tenant = UUID.randomUUID();
        when(registry.schemaFor(tenant)).thenReturn("db32c3180daead4871ae18a6adb1736fa1");
        when(registry.tenantPool()).thenReturn(pool);
        when(pool.getConnection()).thenReturn(connection);
        when(connection.getAutoCommit()).thenReturn(false);

        assertSame(connection, provider.getConnection(tenant.toString()));
        InOrder order = inOrder(connection);
        order.verify(connection).setSchema("db32c3180daead4871ae18a6adb1736fa1");
        order.verify(connection).commit();   // a later rollback must not undo the switch
    }

    @Test
    void releaseResetsToNeutralSchemaAndCloses() throws SQLException {
        when(connection.getAutoCommit()).thenReturn(false);
        provider.releaseConnection(UUID.randomUUID().toString(), connection);
        InOrder order = inOrder(connection);
        order.verify(connection).rollback();
        order.verify(connection).setSchema(TenantConnectionProvider.NEUTRAL_SCHEMA);
        order.verify(connection).close();
    }

    @Test
    void neverFallsBackToAnotherSchema() throws SQLException {
        UUID unknown = UUID.randomUUID();
        when(registry.schemaFor(unknown)).thenThrow(new UnknownTenantException("none"));
        assertThrows(UnknownTenantException.class, () -> provider.getConnection(unknown.toString()));
        assertThrows(UnknownTenantException.class, () -> provider.getConnection("not-a-uuid"));
        assertThrows(UnknownTenantException.class, provider::getAnyConnection);
        verify(pool, never()).getConnection();
    }

    @Test
    void connectionIsClosedIfTheSchemaSwitchFails() throws SQLException {
        UUID tenant = UUID.randomUUID();
        when(registry.schemaFor(tenant)).thenReturn("db32c3180daead4871ae18a6adb1736fa1");
        when(registry.tenantPool()).thenReturn(pool);
        when(pool.getConnection()).thenReturn(connection);
        org.mockito.Mockito.doThrow(new SQLException("boom")).when(connection).setSchema("db32c3180daead4871ae18a6adb1736fa1");
        assertThrows(SQLException.class, () -> provider.getConnection(tenant.toString()));
        verify(connection).close();
    }

    @Test
    void withoutTenantContextTheResolverGivesAnIdThatIsAlwaysRejected() {
        String id = new TenantIdentifierResolver().resolveCurrentTenantIdentifier();
        assertThrows(UnknownTenantException.class, () -> provider.getConnection(id));
    }
}
