/*
 * Copyright (c) 2026 SUSE LLC
 *
 * This software is licensed to you under the GNU General Public License,
 * version 2 (GPLv2). There is NO WARRANTY for this software, express or
 * implied, including the implied warranties of MERCHANTABILITY or FITNESS
 * FOR A PARTICULAR PURPOSE. You should have received a copy of GPLv2
 * along with this software; if not, see
 * http://www.gnu.org/licenses/old-licenses/gpl-2.0.txt.
 *
 * SPDX-License-Identifier: GPL-2.0-only
 */
package com.redhat.rhn.domain.action.ansible;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.redhat.rhn.domain.action.ActionFactoryTest;
import com.redhat.rhn.domain.action.ActionTypeEnum;
import com.redhat.rhn.domain.action.server.ServerAction;
import com.redhat.rhn.domain.action.server.ServerActionTest;
import com.redhat.rhn.domain.server.Server;
import com.redhat.rhn.domain.server.ServerFactory;
import com.redhat.rhn.domain.server.ServerFactoryTest;
import com.redhat.rhn.testing.BaseTestCaseWithUser;
import com.redhat.rhn.testing.TestUtils;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

/**
 * Tests for {@link PlaybookActionFormatter}.
 */
public class PlaybookActionFormatterTest extends BaseTestCaseWithUser {

    private static final String INVENTORY = "/root/inventory.ini";
    private static final String STATE_ID = "module_|-run_ansible_playbook_|-ansible.playbooks_|-run:\n";

    private PlaybookActionFormatter formatter;
    private ServerAction serverAction;

    @BeforeEach
    public void setUp() throws Exception {
        PlaybookAction action = (PlaybookAction) ActionFactoryTest.createAction(user, ActionTypeEnum.TYPE_PLAYBOOK);
        PlaybookActionDetails details = new PlaybookActionDetails();
        details.setInventoryPath(INVENTORY);
        details.setPlaybookPath("/root/playbook.yml");
        action.setDetails(details);
        serverAction = ServerActionTest.createServerAction(ServerFactoryTest.createTestServer(user, true), action);
        formatter = new PlaybookActionFormatter(action);
    }

    /**
     * A playbook scheduled in test mode, or one whose module call failed, stores no playbook return.
     */
    @Test
    public void testGetTargetedSystemsWithoutPlaybookReturn() {
        serverAction.setResultMsg(STATE_ID +
                "  name: ansible.playbooks\n" +
                "  changes: {}\n" +
                "  comment: Module function ansible.playbooks is set to execute\n" +
                "  result: null\n");

        assertEquals("<b>" + INVENTORY + ":</b>", formatter.getTargetedSystems(serverAction, user));
    }

    /**
     * Hosts are read from every play, not only from the first one.
     */
    @Test
    public void testGetTargetedSystemsFromAllPlays() {
        Server first = createServerWithFqdn("first.example.test");
        Server second = createServerWithFqdn("second.example.test");
        serverAction.setResultMsg(STATE_ID +
                "  name: ansible.playbooks\n" +
                "  changes:\n" +
                "    ret:\n" +
                "      plays:\n" +
                "      - play: {name: first play}\n" +
                "        tasks:\n" +
                "        - task: {name: ping}\n" +
                "          hosts: {first.example.test: {}, localhost: {}}\n" +
                "      - play: {name: second play}\n" +
                "        tasks:\n" +
                "        - task: {name: ping}\n" +
                "          hosts: {second.example.test: {}}\n" +
                "  result: true\n");

        String output = formatter.getTargetedSystems(serverAction, user);
        assertTrue(output.startsWith("<b>" + INVENTORY + ":</b><br/>"));
        for (Server s : List.of(first, second)) {
            assertTrue(output.contains(
                    "<a href=\"/rhn/systems/details/Overview.do?sid=" + s.getId() + "\">" + s.getName() + "</a>"));
        }
        assertTrue(output.contains("localhost"));
    }

    /**
     * When the playbook return includes stats, render a per-host summary table including unregistered hosts.
     */
    @Test
    public void testGetTargetedSystemsRendersStatsForAllHosts() {
        Server target = createServerWithFqdn("target.example.test");
        TestUtils.flushAndClearSession();

        serverAction.setResultMsg(STATE_ID +
                "  name: ansible.playbooks\n" +
                "  changes:\n" +
                "    ret:\n" +
                "      stats:\n" +
                "        target.example.test:\n" +
                "          ok: 1.0\n" +
                "          changed: 0.0\n" +
                "          failures: 1.0\n" +
                "          unreachable: 0.0\n" +
                "        localhost:\n" +
                "          ok: 1.0\n" +
                "          changed: 0.0\n" +
                "          failures: 0.0\n" +
                "          unreachable: 0.0\n" +
                "        unregistered-host:\n" +
                "          ok: 1.0\n" +
                "          changed: 2.0\n" +
                "          failures: 0.0\n" +
                "          unreachable: 1.0\n" +
                "  result: false\n");

        String output = formatter.getTargetedSystems(serverAction, user);
        assertTrue(output.contains("<b>" + INVENTORY + ":</b>"));
        assertTrue(output.contains("<a href=\"/rhn/systems/details/Overview.do?sid=" + target.getId() + "\">"));
        assertTrue(output.contains("<td>localhost</td>"));
        assertTrue(output.contains("<td>unregistered-host</td>"));
        assertTrue(output.contains("<td>1</td><td>0</td><td>1</td><td>0</td>"));
        assertTrue(output.contains("<td>1</td><td>2</td><td>0</td><td>1</td>"));
    }

    /**
     * Non-YAML output (such as a syntax error) should not raise an exception.
     */
    @Test
    public void testGetTargetedSystemsToleratesNonYamlReturn() {
        ((PlaybookAction) serverAction.getParentAction()).getDetails().setInventoryPath("");
        serverAction.setResultMsg("ERROR! Syntax error in playbook");

        assertEquals("", formatter.getTargetedSystems(serverAction, user));
    }

    private Server createServerWithFqdn(String fqdn) {
        Server server = ServerFactoryTest.createTestServer(user, true);
        server.addFqdn(fqdn);
        ServerFactory.save(server);
        return server;
    }
}
