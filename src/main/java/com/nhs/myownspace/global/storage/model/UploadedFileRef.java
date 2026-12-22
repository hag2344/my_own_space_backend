package com.nhs.myownspace.global.storage.model;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;

import java.time.LocalDateTime;

/**
 * 이미지와 그 이미지를 쓰는 글의 연결 (이미지 1개 : 글 여러 개).
 * 에디터에서 다른 글의 이미지를 복사해 붙여 넣으면 같은 파일을 여러 글이 함께 쓴다.
 * 파일은 연결이 하나도 남지 않을 때만 지운다.
 */
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Builder
@Entity
@Table(name = "uploaded_file_ref",
        uniqueConstraints = @UniqueConstraint(name = "uq_uploaded_file_ref", columnNames = {"file_id", "ref_type", "ref_id"}),
        indexes = @Index(name = "idx_uploaded_file_ref_ref", columnList = "ref_type, ref_id"))
public class UploadedFileRef {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "file_id", nullable = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    private UploadedFile file;

    @Column(name = "ref_type", length = 50, nullable = false)
    private String refType;

    @Column(name = "ref_id", nullable = false)
    private Long refId;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;
}
