package ch.dboeckli.spring.restmvc.health;

import org.apache.kafka.clients.admin.AdminClient;
import org.apache.kafka.clients.admin.DescribeClusterOptions;
import org.apache.kafka.clients.admin.DescribeClusterResult;
import org.apache.kafka.clients.admin.GroupListing;
import org.apache.kafka.clients.admin.ListGroupsResult;
import org.apache.kafka.clients.admin.ListGroupsOptions;
import org.apache.kafka.clients.admin.ListTopicsResult;
import org.apache.kafka.clients.admin.TopicListing;
import org.apache.kafka.clients.producer.RecordMetadata;
import org.apache.kafka.common.KafkaFuture;
import org.apache.kafka.common.Node;
import org.junit.jupiter.api.Test;
import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.Status;
import org.springframework.kafka.core.KafkaAdmin;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;

import java.util.Collection;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class KafkaHealthIndicatorTest {

    private static final String BOOTSTRAP_SERVERS = "localhost:29092";

    @Test
    void healthReturnsDownWhenSendFails() {
        KafkaTemplate<String, Object> kafkaTemplate = mock(KafkaTemplate.class);
        given(kafkaTemplate.send(anyString(), any())).willThrow(new RuntimeException("send failed"));
        KafkaHealthIndicator indicator = new KafkaHealthIndicator(kafkaTemplate, mock(KafkaAdmin.class),
                BOOTSTRAP_SERVERS);

        Health health = indicator.health();

        assertThat(health.getStatus()).isEqualTo(Status.DOWN);
        assertThat(health.getDetails()).containsEntry("kafkaBootstrapServers", BOOTSTRAP_SERVERS);
        indicator.shutdown();
    }

    @Test
    void healthReturnsDownWhenInterrupted() throws Exception {
        KafkaTemplate<String, Object> kafkaTemplate = mock(KafkaTemplate.class);
        @SuppressWarnings("unchecked")
        CompletableFuture<SendResult<String, Object>> future = mock(CompletableFuture.class);
        given(kafkaTemplate.send(anyString(), any())).willReturn(future);
        given(future.get(anyLong(), any(TimeUnit.class))).willThrow(new InterruptedException("interrupted"));
        KafkaHealthIndicator indicator = new KafkaHealthIndicator(kafkaTemplate, mock(KafkaAdmin.class),
                BOOTSTRAP_SERVERS);

        Health health = indicator.health();

        assertThat(health.getStatus()).isEqualTo(Status.DOWN);
        assertThat(Thread.interrupted()).isTrue();
        indicator.shutdown();
    }

    @Test
    void healthReturnsUpWithDetailsAndReusesAdminClient() throws Exception {
        AdminClient adminClient = mockAdminClient();
        KafkaHealthIndicator indicator = createHealthyIndicator(adminClient);

        Health firstHealth = indicator.health();
        Health secondHealth = indicator.health();

        assertThat(firstHealth.getStatus()).isEqualTo(Status.UP);
        assertThat(secondHealth.getStatus()).isEqualTo(Status.UP);
        assertThat(firstHealth.getDetails()).containsEntry("kafkaBootstrapServers", BOOTSTRAP_SERVERS)
            .containsEntry("kafkaResponse", "Topic: health-check, Partition: 0, Offset: 0")
            .containsEntry("clusterId", "cluster-id")
            .containsEntry("nodes", List.of("localhost:9092"))
            .containsEntry("consumerGroups", List.of("group"))
            .containsEntry("topics", List.of("health-check"));
        verify(adminClient, org.mockito.Mockito.times(2)).listGroups(any(ListGroupsOptions.class));
        indicator.shutdown();
        verify(adminClient).close();
    }

    @Test
    void shutdownSwallowsAdminClientCloseFailures() throws Exception {
        AdminClient adminClient = mockAdminClient();
        doThrow(new RuntimeException("close failed")).when(adminClient).close();
        KafkaHealthIndicator indicator = createHealthyIndicator(adminClient);

        indicator.health();
        indicator.shutdown();

        verify(adminClient).close();
    }

    @SuppressWarnings("unchecked")
    private static KafkaHealthIndicator createHealthyIndicator(AdminClient adminClient) throws Exception {
        KafkaTemplate<String, Object> kafkaTemplate = mock(KafkaTemplate.class);
        CompletableFuture<SendResult<String, Object>> future = mock(CompletableFuture.class);
        SendResult<String, Object> sendResult = mock(SendResult.class);
        RecordMetadata metadata = mock(RecordMetadata.class);
        given(metadata.topic()).willReturn("health-check");
        given(metadata.partition()).willReturn(0);
        given(metadata.offset()).willReturn(0L);
        given(sendResult.getRecordMetadata()).willReturn(metadata);
        given(future.get(anyLong(), any(TimeUnit.class))).willReturn(sendResult);
        given(kafkaTemplate.send(eq("health-check"), eq("health-check-message"))).willReturn(future);
        return new KafkaHealthIndicator(kafkaTemplate, mock(KafkaAdmin.class), BOOTSTRAP_SERVERS) {
            @Override
            protected AdminClient createAdminClient() {
                return adminClient;
            }
        };
    }

    @SuppressWarnings("unchecked")
    private static AdminClient mockAdminClient() {
        AdminClient adminClient = mock(AdminClient.class);
        GroupListing groupListing = mock(GroupListing.class);
        given(groupListing.groupId()).willReturn("group");
        TopicListing topicListing = mock(TopicListing.class);
        given(topicListing.name()).willReturn("health-check");
        Node node = new Node(1, "localhost", 9092);

        DescribeClusterResult describeCluster = mock(DescribeClusterResult.class);
        given(describeCluster.clusterId()).willReturn(KafkaFuture.completedFuture("cluster-id"));
        given(describeCluster.nodes()).willReturn(KafkaFuture.completedFuture(List.of(node)));

        ListGroupsResult groups = mock(ListGroupsResult.class);
        given(groups.all()).willReturn(KafkaFuture.<Collection<GroupListing>>completedFuture(List.of(groupListing)));

        ListTopicsResult topics = mock(ListTopicsResult.class);
        given(topics.listings())
            .willReturn(KafkaFuture.<Collection<TopicListing>>completedFuture(List.of(topicListing)));

        given(adminClient.listGroups(any(ListGroupsOptions.class))).willReturn(groups);
        given(adminClient.describeCluster(any(DescribeClusterOptions.class))).willReturn(describeCluster);
        given(adminClient.listTopics()).willReturn(topics);
        return adminClient;
    }

}
