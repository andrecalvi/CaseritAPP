--
-- PostgreSQL database dump
--

\restrict BtlluCcYk5boeKaOIFIorhmIpwuIUKzXM6vP9N8sSiJQ2oGxynT27MyRwMGcImY

-- Dumped from database version 18.4
-- Dumped by pg_dump version 18.4

SET statement_timeout = 0;
SET lock_timeout = 0;
SET idle_in_transaction_session_timeout = 0;
SET transaction_timeout = 0;
SET client_encoding = 'UTF8';
SET standard_conforming_strings = on;
SELECT pg_catalog.set_config('search_path', '', false);
SET check_function_bodies = false;
SET xmloption = content;
SET client_min_messages = warning;
SET row_security = off;

SET default_tablespace = '';

SET default_table_access_method = heap;

--
-- Name: audit; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.audit (
    id text NOT NULL,
    actor_id text NOT NULL,
    actor_name text DEFAULT ''::text NOT NULL,
    action text DEFAULT ''::text NOT NULL,
    resource text DEFAULT ''::text NOT NULL,
    detail text DEFAULT ''::text NOT NULL,
    at timestamp with time zone,
    ord integer DEFAULT 0 NOT NULL
);


--
-- Name: businesses; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.businesses (
    id text NOT NULL,
    owner_id text,
    name text DEFAULT ''::text NOT NULL,
    type text DEFAULT ''::text NOT NULL,
    category text DEFAULT ''::text NOT NULL,
    description text DEFAULT ''::text NOT NULL,
    address text DEFAULT ''::text NOT NULL,
    city text DEFAULT ''::text NOT NULL,
    zone text DEFAULT ''::text NOT NULL,
    hours text DEFAULT ''::text NOT NULL,
    phone text DEFAULT ''::text NOT NULL,
    lat double precision DEFAULT 0 NOT NULL,
    lng double precision DEFAULT 0 NOT NULL,
    shipping_cents bigint DEFAULT 0 NOT NULL,
    is_open boolean DEFAULT false NOT NULL,
    approved boolean DEFAULT false NOT NULL,
    suspended boolean DEFAULT false NOT NULL,
    owner_disabled boolean DEFAULT false NOT NULL,
    paid_until timestamp with time zone,
    review_note text DEFAULT ''::text NOT NULL,
    image text DEFAULT ''::text NOT NULL,
    created_at timestamp with time zone,
    ord integer DEFAULT 0 NOT NULL,
    qr text DEFAULT ''::text NOT NULL
);


--
-- Name: notifications; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.notifications (
    id text NOT NULL,
    user_id text NOT NULL,
    message text DEFAULT ''::text NOT NULL,
    at timestamp with time zone,
    is_read boolean DEFAULT false NOT NULL,
    ord integer DEFAULT 0 NOT NULL
);


--
-- Name: order_lines; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.order_lines (
    order_id text NOT NULL,
    ord integer NOT NULL,
    product_id text NOT NULL,
    name text DEFAULT ''::text NOT NULL,
    unit_price_cents bigint DEFAULT 0 NOT NULL,
    quantity bigint DEFAULT 0 NOT NULL
);


--
-- Name: order_timeline; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.order_timeline (
    order_id text NOT NULL,
    ord integer NOT NULL,
    status text DEFAULT ''::text NOT NULL,
    at timestamp with time zone
);


--
-- Name: orders; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.orders (
    id text NOT NULL,
    request_id text DEFAULT ''::text NOT NULL,
    customer_id text NOT NULL,
    business_id text NOT NULL,
    business_name text DEFAULT ''::text NOT NULL,
    customer text DEFAULT ''::text NOT NULL,
    phone text DEFAULT ''::text NOT NULL,
    address text DEFAULT ''::text NOT NULL,
    notes text DEFAULT ''::text NOT NULL,
    lat double precision DEFAULT 0 NOT NULL,
    lng double precision DEFAULT 0 NOT NULL,
    shipping_cents bigint DEFAULT 0 NOT NULL,
    total_cents bigint DEFAULT 0 NOT NULL,
    status text,
    driver_name text,
    driver_phone text,
    payment_method text DEFAULT ''::text NOT NULL,
    created_at timestamp with time zone,
    ord integer DEFAULT 0 NOT NULL,
    payment_receipt text DEFAULT ''::text NOT NULL,
    review_note text DEFAULT ''::text NOT NULL,
    CONSTRAINT orders_payment_valid CHECK ((payment_method = ANY (ARRAY['cash_on_delivery'::text, 'qr'::text]))),
    CONSTRAINT orders_status_valid CHECK (((status IS NULL) OR (status = ANY (ARRAY['received'::text, 'onWay'::text, 'delivered'::text, 'rejected'::text]))))
);


--
-- Name: payments; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.payments (
    id text NOT NULL,
    business_id text NOT NULL,
    request_id text DEFAULT ''::text NOT NULL,
    reference text DEFAULT ''::text NOT NULL,
    receipt text DEFAULT ''::text NOT NULL,
    amount_cents bigint DEFAULT 0 NOT NULL,
    days bigint DEFAULT 0 NOT NULL,
    status text NOT NULL,
    note text DEFAULT ''::text NOT NULL,
    created_at timestamp with time zone,
    reviewed_at timestamp with time zone,
    reviewer_id text,
    reviewer_name text,
    ord integer DEFAULT 0 NOT NULL,
    CONSTRAINT payments_status_valid CHECK ((status = ANY (ARRAY['pending'::text, 'approved'::text, 'rejected'::text])))
);


--
-- Name: products; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.products (
    id text NOT NULL,
    business_id text NOT NULL,
    name text DEFAULT ''::text NOT NULL,
    category text DEFAULT ''::text NOT NULL,
    description text DEFAULT ''::text NOT NULL,
    price_cents bigint DEFAULT 0 NOT NULL,
    stock bigint DEFAULT 0 NOT NULL,
    active boolean DEFAULT false NOT NULL,
    image text DEFAULT ''::text NOT NULL,
    ord integer DEFAULT 0 NOT NULL
);


--
-- Name: users; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.users (
    id text NOT NULL,
    name text DEFAULT ''::text NOT NULL,
    email text NOT NULL,
    role text NOT NULL,
    credential text DEFAULT ''::text NOT NULL,
    disabled boolean DEFAULT false NOT NULL,
    auth_version bigint DEFAULT 0 NOT NULL,
    ord integer DEFAULT 0 NOT NULL,
    CONSTRAINT users_role_valid CHECK ((role = ANY (ARRAY['client'::text, 'owner'::text, 'admin'::text])))
);


--
-- Name: v_el_canchero_info; Type: VIEW; Schema: public; Owner: -
--

CREATE VIEW public.v_el_canchero_info AS
 SELECT id,
    owner_id,
    name,
    type,
    category,
    description,
    address,
    city,
    zone,
    hours,
    phone,
    lat,
    lng,
    shipping_cents,
    is_open,
    approved,
    suspended,
    owner_disabled,
    paid_until,
    review_note,
    image,
    created_at,
    ord,
    qr
   FROM public.businesses
  WHERE (id = 'e44b90a8-133f-49ea-acbc-af738c446d52'::text);


--
-- Name: v_el_canchero_pagos; Type: VIEW; Schema: public; Owner: -
--

CREATE VIEW public.v_el_canchero_pagos AS
 SELECT id,
    business_id,
    request_id,
    reference,
    receipt,
    amount_cents,
    days,
    status,
    note,
    created_at,
    reviewed_at,
    reviewer_id,
    reviewer_name,
    ord
   FROM public.payments
  WHERE (business_id = 'e44b90a8-133f-49ea-acbc-af738c446d52'::text);


--
-- Name: v_el_canchero_pedidos; Type: VIEW; Schema: public; Owner: -
--

CREATE VIEW public.v_el_canchero_pedidos AS
 SELECT id,
    request_id,
    customer_id,
    business_id,
    business_name,
    customer,
    phone,
    address,
    notes,
    lat,
    lng,
    shipping_cents,
    total_cents,
    status,
    driver_name,
    driver_phone,
    payment_method,
    created_at,
    ord,
    payment_receipt,
    review_note
   FROM public.orders
  WHERE (business_id = 'e44b90a8-133f-49ea-acbc-af738c446d52'::text);


--
-- Name: v_el_canchero_platos; Type: VIEW; Schema: public; Owner: -
--

CREATE VIEW public.v_el_canchero_platos AS
 SELECT id,
    business_id,
    name,
    category,
    description,
    price_cents,
    stock,
    active,
    image,
    ord
   FROM public.products
  WHERE (business_id = 'e44b90a8-133f-49ea-acbc-af738c446d52'::text);


--
-- Name: v_la_caserita_info; Type: VIEW; Schema: public; Owner: -
--

CREATE VIEW public.v_la_caserita_info AS
 SELECT id,
    owner_id,
    name,
    type,
    category,
    description,
    address,
    city,
    zone,
    hours,
    phone,
    lat,
    lng,
    shipping_cents,
    is_open,
    approved,
    suspended,
    owner_disabled,
    paid_until,
    review_note,
    image,
    created_at,
    ord,
    qr
   FROM public.businesses
  WHERE (id = 'aa448a5d-033f-458d-b2ba-df9d1e7b8d03'::text);


--
-- Name: v_la_caserita_pagos; Type: VIEW; Schema: public; Owner: -
--

CREATE VIEW public.v_la_caserita_pagos AS
 SELECT id,
    business_id,
    request_id,
    reference,
    receipt,
    amount_cents,
    days,
    status,
    note,
    created_at,
    reviewed_at,
    reviewer_id,
    reviewer_name,
    ord
   FROM public.payments
  WHERE (business_id = 'aa448a5d-033f-458d-b2ba-df9d1e7b8d03'::text);


--
-- Name: v_la_caserita_pedidos; Type: VIEW; Schema: public; Owner: -
--

CREATE VIEW public.v_la_caserita_pedidos AS
 SELECT id,
    request_id,
    customer_id,
    business_id,
    business_name,
    customer,
    phone,
    address,
    notes,
    lat,
    lng,
    shipping_cents,
    total_cents,
    status,
    driver_name,
    driver_phone,
    payment_method,
    created_at,
    ord,
    payment_receipt,
    review_note
   FROM public.orders
  WHERE (business_id = 'aa448a5d-033f-458d-b2ba-df9d1e7b8d03'::text);


--
-- Name: v_la_caserita_platos; Type: VIEW; Schema: public; Owner: -
--

CREATE VIEW public.v_la_caserita_platos AS
 SELECT id,
    business_id,
    name,
    category,
    description,
    price_cents,
    stock,
    active,
    image,
    ord
   FROM public.products
  WHERE (business_id = 'aa448a5d-033f-458d-b2ba-df9d1e7b8d03'::text);


--
-- Name: v_la_mesa_de_la_esquina_info; Type: VIEW; Schema: public; Owner: -
--

CREATE VIEW public.v_la_mesa_de_la_esquina_info AS
 SELECT id,
    owner_id,
    name,
    type,
    category,
    description,
    address,
    city,
    zone,
    hours,
    phone,
    lat,
    lng,
    shipping_cents,
    is_open,
    approved,
    suspended,
    owner_disabled,
    paid_until,
    review_note,
    image,
    created_at,
    ord,
    qr
   FROM public.businesses
  WHERE (id = '1d7e7ca6-f1bf-4ec6-bffb-cbd1f5725542'::text);


--
-- Name: v_la_mesa_de_la_esquina_pagos; Type: VIEW; Schema: public; Owner: -
--

CREATE VIEW public.v_la_mesa_de_la_esquina_pagos AS
 SELECT id,
    business_id,
    request_id,
    reference,
    receipt,
    amount_cents,
    days,
    status,
    note,
    created_at,
    reviewed_at,
    reviewer_id,
    reviewer_name,
    ord
   FROM public.payments
  WHERE (business_id = '1d7e7ca6-f1bf-4ec6-bffb-cbd1f5725542'::text);


--
-- Name: v_la_mesa_de_la_esquina_pedidos; Type: VIEW; Schema: public; Owner: -
--

CREATE VIEW public.v_la_mesa_de_la_esquina_pedidos AS
 SELECT id,
    request_id,
    customer_id,
    business_id,
    business_name,
    customer,
    phone,
    address,
    notes,
    lat,
    lng,
    shipping_cents,
    total_cents,
    status,
    driver_name,
    driver_phone,
    payment_method,
    created_at,
    ord,
    payment_receipt,
    review_note
   FROM public.orders
  WHERE (business_id = '1d7e7ca6-f1bf-4ec6-bffb-cbd1f5725542'::text);


--
-- Name: v_la_mesa_de_la_esquina_platos; Type: VIEW; Schema: public; Owner: -
--

CREATE VIEW public.v_la_mesa_de_la_esquina_platos AS
 SELECT id,
    business_id,
    name,
    category,
    description,
    price_cents,
    stock,
    active,
    image,
    ord
   FROM public.products
  WHERE (business_id = '1d7e7ca6-f1bf-4ec6-bffb-cbd1f5725542'::text);


--
-- Name: v_sabor_del_valle_info; Type: VIEW; Schema: public; Owner: -
--

CREATE VIEW public.v_sabor_del_valle_info AS
 SELECT id,
    owner_id,
    name,
    type,
    category,
    description,
    address,
    city,
    zone,
    hours,
    phone,
    lat,
    lng,
    shipping_cents,
    is_open,
    approved,
    suspended,
    owner_disabled,
    paid_until,
    review_note,
    image,
    created_at,
    ord,
    qr
   FROM public.businesses
  WHERE (id = '2534aaec-6ec2-4a2c-b68a-edf22d46475b'::text);


--
-- Name: v_sabor_del_valle_pagos; Type: VIEW; Schema: public; Owner: -
--

CREATE VIEW public.v_sabor_del_valle_pagos AS
 SELECT id,
    business_id,
    request_id,
    reference,
    receipt,
    amount_cents,
    days,
    status,
    note,
    created_at,
    reviewed_at,
    reviewer_id,
    reviewer_name,
    ord
   FROM public.payments
  WHERE (business_id = '2534aaec-6ec2-4a2c-b68a-edf22d46475b'::text);


--
-- Name: v_sabor_del_valle_pedidos; Type: VIEW; Schema: public; Owner: -
--

CREATE VIEW public.v_sabor_del_valle_pedidos AS
 SELECT id,
    request_id,
    customer_id,
    business_id,
    business_name,
    customer,
    phone,
    address,
    notes,
    lat,
    lng,
    shipping_cents,
    total_cents,
    status,
    driver_name,
    driver_phone,
    payment_method,
    created_at,
    ord,
    payment_receipt,
    review_note
   FROM public.orders
  WHERE (business_id = '2534aaec-6ec2-4a2c-b68a-edf22d46475b'::text);


--
-- Name: v_sabor_del_valle_platos; Type: VIEW; Schema: public; Owner: -
--

CREATE VIEW public.v_sabor_del_valle_platos AS
 SELECT id,
    business_id,
    name,
    category,
    description,
    price_cents,
    stock,
    active,
    image,
    ord
   FROM public.products
  WHERE (business_id = '2534aaec-6ec2-4a2c-b68a-edf22d46475b'::text);


--
-- Name: audit audit_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.audit
    ADD CONSTRAINT audit_pkey PRIMARY KEY (id);


--
-- Name: businesses businesses_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.businesses
    ADD CONSTRAINT businesses_pkey PRIMARY KEY (id);


--
-- Name: notifications notifications_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.notifications
    ADD CONSTRAINT notifications_pkey PRIMARY KEY (id);


--
-- Name: order_lines order_lines_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.order_lines
    ADD CONSTRAINT order_lines_pkey PRIMARY KEY (order_id, ord);


--
-- Name: order_timeline order_timeline_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.order_timeline
    ADD CONSTRAINT order_timeline_pkey PRIMARY KEY (order_id, ord);


--
-- Name: orders orders_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.orders
    ADD CONSTRAINT orders_pkey PRIMARY KEY (id);


--
-- Name: payments payments_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.payments
    ADD CONSTRAINT payments_pkey PRIMARY KEY (id);


--
-- Name: products products_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.products
    ADD CONSTRAINT products_pkey PRIMARY KEY (id);


--
-- Name: users users_email_key; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.users
    ADD CONSTRAINT users_email_key UNIQUE (email);


--
-- Name: users users_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.users
    ADD CONSTRAINT users_pkey PRIMARY KEY (id);


--
-- Name: businesses_owner; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX businesses_owner ON public.businesses USING btree (owner_id);


--
-- Name: notifications_user; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX notifications_user ON public.notifications USING btree (user_id);


--
-- Name: orders_business; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX orders_business ON public.orders USING btree (business_id);


--
-- Name: orders_customer; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX orders_customer ON public.orders USING btree (customer_id);


--
-- Name: orders_solicitud; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX orders_solicitud ON public.orders USING btree (customer_id, request_id);


--
-- Name: payments_business; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX payments_business ON public.payments USING btree (business_id);


--
-- Name: payments_solicitud; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX payments_solicitud ON public.payments USING btree (business_id, request_id);


--
-- Name: payments_una_pendiente; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX payments_una_pendiente ON public.payments USING btree (business_id) WHERE (status = 'pending'::text);


--
-- Name: products_business; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX products_business ON public.products USING btree (business_id);


--
-- Name: audit audit_actor_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.audit
    ADD CONSTRAINT audit_actor_id_fkey FOREIGN KEY (actor_id) REFERENCES public.users(id) DEFERRABLE INITIALLY DEFERRED;


--
-- Name: businesses businesses_owner_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.businesses
    ADD CONSTRAINT businesses_owner_id_fkey FOREIGN KEY (owner_id) REFERENCES public.users(id) DEFERRABLE INITIALLY DEFERRED;


--
-- Name: notifications notifications_user_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.notifications
    ADD CONSTRAINT notifications_user_id_fkey FOREIGN KEY (user_id) REFERENCES public.users(id) ON DELETE CASCADE DEFERRABLE INITIALLY DEFERRED;


--
-- Name: order_lines order_lines_order_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.order_lines
    ADD CONSTRAINT order_lines_order_id_fkey FOREIGN KEY (order_id) REFERENCES public.orders(id) ON DELETE CASCADE DEFERRABLE INITIALLY DEFERRED;


--
-- Name: order_lines order_lines_product_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.order_lines
    ADD CONSTRAINT order_lines_product_id_fkey FOREIGN KEY (product_id) REFERENCES public.products(id) DEFERRABLE INITIALLY DEFERRED;


--
-- Name: order_timeline order_timeline_order_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.order_timeline
    ADD CONSTRAINT order_timeline_order_id_fkey FOREIGN KEY (order_id) REFERENCES public.orders(id) ON DELETE CASCADE DEFERRABLE INITIALLY DEFERRED;


--
-- Name: orders orders_business_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.orders
    ADD CONSTRAINT orders_business_id_fkey FOREIGN KEY (business_id) REFERENCES public.businesses(id) DEFERRABLE INITIALLY DEFERRED;


--
-- Name: orders orders_customer_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.orders
    ADD CONSTRAINT orders_customer_id_fkey FOREIGN KEY (customer_id) REFERENCES public.users(id) DEFERRABLE INITIALLY DEFERRED;


--
-- Name: payments payments_business_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.payments
    ADD CONSTRAINT payments_business_id_fkey FOREIGN KEY (business_id) REFERENCES public.businesses(id) ON DELETE CASCADE DEFERRABLE INITIALLY DEFERRED;


--
-- Name: payments payments_reviewer_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.payments
    ADD CONSTRAINT payments_reviewer_id_fkey FOREIGN KEY (reviewer_id) REFERENCES public.users(id) DEFERRABLE INITIALLY DEFERRED;


--
-- Name: products products_business_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.products
    ADD CONSTRAINT products_business_id_fkey FOREIGN KEY (business_id) REFERENCES public.businesses(id) ON DELETE CASCADE DEFERRABLE INITIALLY DEFERRED;


--
-- PostgreSQL database dump complete
--

\unrestrict BtlluCcYk5boeKaOIFIorhmIpwuIUKzXM6vP9N8sSiJQ2oGxynT27MyRwMGcImY

